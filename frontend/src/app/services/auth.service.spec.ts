import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { authInterceptor } from '../interceptors/auth.interceptor';
import { FULL_FIELDS } from '../testing/test-entries';
import { AuthService } from './auth.service';
import { FieldService } from './field.service';
import { PageLoadService } from './page-load.service';

describe('AuthService', () => {
  let auth: AuthService;
  let http: HttpTestingController;
  let load: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    load = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: PageLoadService, useValue: { load } },
      ],
    });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function login(status: number): Promise<string> {
    const result = auth.login('secret');
    const req = http.expectOne('/api/auth/login');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ password: 'secret' });
    req.flush(null, { status, statusText: String(status) });
    return result;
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
  });

  it('logout calls the backend, forgets the session and the field list, and loads the login page', async () => {
    await login(204);
    const fields = TestBed.inject(FieldService);
    const loaded = firstValueFrom(fields.load());
    http.expectOne('/api/fields').flush(FULL_FIELDS);
    await loaded;
    const out = auth.logout();
    http.expectOne('/api/auth/logout').flush(null, { status: 204, statusText: 'No Content' });
    await out;
    expect(auth.loggedIn()).toBe(false);
    expect(fields.fields()).toEqual([]);
    expect(load).toHaveBeenLastCalledWith('/login');
  });

  it('logout loads the login page even when the backend is gone', async () => {
    const out = auth.logout();
    http.expectOne('/api/auth/logout').flush(null, { status: 0, statusText: 'Unknown Error' });
    await out;
    expect(load).toHaveBeenCalledExactlyOnceWith('/login');
  });

  it('a 401 from any API call ends the session and loads the login page', async () => {
    await login(204);
    const call = firstValueFrom(TestBed.inject(HttpClient).get('/api/entries')).catch(() => 'failed');
    http.expectOne('/api/entries').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(await call).toBe('failed');
    expect(auth.loggedIn()).toBe(false);
    expect(load).toHaveBeenLastCalledWith('/login');
  });
});
