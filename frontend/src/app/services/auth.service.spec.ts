import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { authInterceptor } from '../interceptors/auth.interceptor';
import { FULL_FIELDS } from '../testing/test-entries';
import { AuthService } from './auth.service';
import { FieldService } from './field.service';

describe('AuthService', () => {
  let auth: AuthService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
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
    if (status === 204) {
      (await vi.waitFor(() => http.expectOne('/api/fields'))).flush([]);
    }
    return result;
  }

  it('a successful login marks the session as logged in and reloads the field list', async () => {
    expect(await login(204)).toBe('ok');
    expect(auth.loggedIn()).toBe(true);
  });

  it('reports a wrong password and the rate limit', async () => {
    expect(await login(401)).toBe('wrong');
    expect(auth.loggedIn()).toBe(false);
    expect(await login(429)).toBe('limited');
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
  });

  it('logout calls the backend and forgets the session', async () => {
    await login(204);
    const out = auth.logout();
    http.expectOne('/api/auth/logout').flush(null, { status: 204, statusText: 'No Content' });
    await out;
    expect(auth.loggedIn()).toBe(false);
  });

  // review R11: a failed field reload after a normal-mode login must not keep the full-mode list (with `hidden`)
  it('logout forgets the field list, so a failed reload never keeps the previous session`s hidden field', async () => {
    const fields = TestBed.inject(FieldService);
    const loaded = firstValueFrom(fields.load());
    http.expectOne('/api/fields').flush(FULL_FIELDS);
    await loaded;
    expect(fields.field('hidden')).toBeDefined();

    const out = auth.logout();
    http.expectOne('/api/auth/logout').flush(null, { status: 204, statusText: 'No Content' });
    await out;
    expect(fields.field('hidden')).toBeUndefined();
    expect(fields.fields()).toEqual([]);
    expect(fields.loaded()).toBe(false);

    const result = auth.login('secret');
    http.expectOne('/api/auth/login').flush(null, { status: 204, statusText: 'No Content' });
    (await vi.waitFor(() => http.expectOne('/api/fields'))).flush(null, { status: 500, statusText: 'Error' });
    expect(await result).toBe('ok');
    expect(fields.field('hidden')).toBeUndefined();
    expect(fields.fields()).toEqual([]);
  });

  it('an expired session (401) forgets the field list too', async () => {
    const fields = TestBed.inject(FieldService);
    const loaded = firstValueFrom(fields.load());
    http.expectOne('/api/fields').flush(FULL_FIELDS);
    await loaded;
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const call = firstValueFrom(TestBed.inject(HttpClient).get('/api/entries')).catch(() => 'failed');
    http.expectOne('/api/entries').flush(null, { status: 401, statusText: 'Unauthorized' });
    await call;
    expect(fields.field('hidden')).toBeUndefined();
    expect(fields.fields()).toEqual([]);
  });

  it('a 401 from any API call sends the user to the login page', async () => {
    await login(204);
    const router = TestBed.inject(Router);
    const navigate = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const call = firstValueFrom(TestBed.inject(HttpClient).get('/api/entries')).catch(() => 'failed');
    http.expectOne('/api/entries').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(await call).toBe('failed');
    expect(auth.loggedIn()).toBe(false);
    expect(navigate).toHaveBeenCalledWith(['/login']);
  });
});
