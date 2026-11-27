import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { authInterceptor } from '../interceptors/auth.interceptor';
import { FULL_FIELDS } from '../testing/test-entries';
import { AuthService, SESSION_CHANNEL } from './auth.service';
import { FieldService } from './field.service';
import { PageLoadService } from './page-load.service';

describe('AuthService', () => {
  let auth: AuthService;
  let http: HttpTestingController;
  let load: ReturnType<typeof vi.fn>;
  let reload: ReturnType<typeof vi.fn>;
  // A real channel per test with a name of its own (specs of other files run in parallel); `otherTab` is a second
  // channel on it, as another tab of the app would have.
  let channel: BroadcastChannel;
  let otherTab: BroadcastChannel;
  let posted: ReturnType<typeof vi.spyOn>;
  let received: unknown[];

  beforeEach(() => {
    load = vi.fn();
    reload = vi.fn();
    const name = `test-${crypto.randomUUID()}`;
    channel = new BroadcastChannel(name);
    otherTab = new BroadcastChannel(name);
    received = [];
    otherTab.onmessage = (event: MessageEvent) => received.push(event.data);
    posted = vi.spyOn(channel, 'postMessage');
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: PageLoadService, useValue: { load, reload } },
        { provide: SESSION_CHANNEL, useValue: channel },
      ],
    });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    channel.close();
    otherTab.close();
    // a login leaves the ranking's login mark (step 23.8); it must not reach login-mark.spec in the same worker
    sessionStorage.clear();
  });

  async function login(status: number): Promise<string> {
    const result = auth.login('secret');
    const req = http.expectOne('/api/auth/login');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ password: 'secret' });
    req.flush(null, { status, statusText: String(status) });
    return result;
  }

  /** The session the guard confirmed when this page was loaded. */
  async function confirmedSession(): Promise<void> {
    const ok = firstValueFrom(auth.check());
    http.expectOne('/api/auth/session').flush(null, { status: 204, statusText: 'No Content' });
    expect(await ok).toBe(true);
  }

  function apiCallAnswers401(): Promise<unknown> {
    const call = firstValueFrom(TestBed.inject(HttpClient).get('/api/entries')).catch(() => 'failed');
    http.expectOne('/api/entries').flush(null, { status: 401, statusText: 'Unauthorized' });
    return call;
  }

  it('a successful login marks the session as logged in and loads the app again', async () => {
    expect(await login(204)).toBe('ok');
    expect(auth.loggedIn()).toBe(true);
    // a new page load: the server serves the build of the new session
    expect(load).toHaveBeenCalledExactlyOnceWith('/');
  });

  it('reports a wrong password and the rate limit, and stays on the page', async () => {
    expect(await login(401)).toBe('wrong');
    expect(auth.loggedIn()).toBe(false);
    expect(await login(429)).toBe('limited');
    expect(await login(500)).toBe('error');
    expect(load).not.toHaveBeenCalled();
    // nothing changed, so the other tabs aren't told
    expect(posted).not.toHaveBeenCalled();
  });

  it('checks the session with the backend', async () => {
    const ok = firstValueFrom(auth.check());
    http.expectOne('/api/auth/session').flush(null, { status: 204, statusText: 'No Content' });
    expect(await ok).toBe(true);
    expect(auth.loggedIn()).toBe(true);

    const no = firstValueFrom(auth.check());
    http.expectOne('/api/auth/session').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(await no).toBe(false);
    expect(auth.loggedIn()).toBe(false);
    // the session check itself never reloads (it is how the guard finds out)
    expect(load).not.toHaveBeenCalled();
    expect(posted).not.toHaveBeenCalled();
  });

  it('logout calls the backend, forgets the session and the field list, and loads the login page', async () => {
    await confirmedSession();
    const fields = TestBed.inject(FieldService);
    const loaded = firstValueFrom(fields.load());
    http.expectOne('/api/fields').flush(FULL_FIELDS);
    await loaded;
    const out = auth.logout();
    http.expectOne('/api/auth/logout').flush(null, { status: 204, statusText: 'No Content' });
    await out;
    expect(auth.loggedIn()).toBe(false);
    expect(fields.fields()).toEqual([]);
    expect(load).toHaveBeenCalledExactlyOnceWith('/login');
  });

  it('logout loads the login page even when the backend is gone', async () => {
    const out = auth.logout();
    http.expectOne('/api/auth/logout').flush(null, { status: 0, statusText: 'Unknown Error' });
    await out;
    expect(load).toHaveBeenCalledExactlyOnceWith('/login');
  });

  it('a 401 from any API call ends the session and loads the login page', async () => {
    await confirmedSession();
    expect(await apiCallAnswers401()).toBe('failed');
    expect(auth.loggedIn()).toBe(false);
    expect(load).toHaveBeenCalledExactlyOnceWith('/login');
  });

  describe('other tabs (review R52)', () => {
    it('a login tells the other tabs exactly once', async () => {
      await login(204);
      expect(posted).toHaveBeenCalledOnce();
      await vi.waitFor(() => expect(received).toHaveLength(1));
    });

    it('a logout tells the other tabs exactly once', async () => {
      await confirmedSession();
      const out = auth.logout();
      http.expectOne('/api/auth/logout').flush(null, { status: 204, statusText: 'No Content' });
      await out;
      expect(posted).toHaveBeenCalledOnce();
      await vi.waitFor(() => expect(received).toHaveLength(1));
    });

    it('a 401 of the session this page confirmed tells the other tabs exactly once', async () => {
      await confirmedSession();
      await apiCallAnswers401();
      await apiCallAnswers401();
      expect(posted).toHaveBeenCalledOnce();
      expect(load).toHaveBeenCalledExactlyOnceWith('/login');
    });

    it('a message from another tab loads the page again, and nothing that follows tells the other tabs', async () => {
      await confirmedSession();
      otherTab.postMessage('changed');
      await vi.waitFor(() => expect(reload).toHaveBeenCalledOnce());
      expect(posted).not.toHaveBeenCalled();
      // a request still running when the message came now answers 401: the page is already being loaded again
      await apiCallAnswers401();
      expect(posted).not.toHaveBeenCalled();
      expect(load).not.toHaveBeenCalled();
      expect(reload).toHaveBeenCalledOnce();
    });

    it('a 401 without a session this page confirmed (a tab another tab loaded again) tells no one', async () => {
      await apiCallAnswers401();
      expect(load).toHaveBeenCalledExactlyOnceWith('/login');
      expect(posted).not.toHaveBeenCalled();
    });
  });
});

describe('SESSION_CHANNEL', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('is a channel with a neutral name, and none where the browser has no BroadcastChannel', () => {
    const channel = TestBed.inject(SESSION_CHANNEL);
    expect(channel).toBeInstanceOf(BroadcastChannel);
    expect(channel?.name).toBe('session');
    channel?.close();
    TestBed.resetTestingModule();

    vi.stubGlobal('BroadcastChannel', undefined);
    expect(TestBed.inject(SESSION_CHANNEL)).toBeNull();
  });
});
