import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { LoginExtrasComponent } from '../../components/login-extras/login-extras.component';
import { SESSION_CHANNEL } from '../../services/auth.service';
import { PageLoadService } from '../../services/page-load.service';
import { LoginPage } from './login.page';

describe('LoginPage', () => {
  let fixture: ComponentFixture<LoginPage>;
  let http: HttpTestingController;
  let load: ReturnType<typeof vi.fn>;

  beforeEach(async () => {
    load = vi.fn();
    TestBed.configureTestingModule({
      imports: [LoginPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: PageLoadService, useValue: { load, reload: vi.fn() } },
        { provide: SESSION_CHANNEL, useValue: null },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(LoginPage);
    await fixture.whenStable();
  });

  afterEach(() => {
    http.verify();
    // a login leaves the ranking's login mark (step 23.8); it must not reach login-mark.spec in the same worker
    sessionStorage.clear();
  });

  const el = () => fixture.nativeElement as HTMLElement;

  async function submit(password: string, status: number) {
    const input = el().querySelector('input[type=password]') as HTMLInputElement;
    input.value = password;
    input.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    const done = fixture.componentInstance.submit();
    const req = http.expectOne('/api/auth/login');
    expect(req.request.body).toEqual({ password });
    req.flush(null, { status, statusText: String(status) });
    await done;
    await fixture.whenStable();
  }

  it('shows a generic message for a wrong password', async () => {
    await submit('nope', 401);
    expect(el().querySelector('[role=alert]')?.textContent).toContain('Wrong password');
  });

  it('shows the rate limit message', async () => {
    await submit('nope', 429);
    expect(el().querySelector('[role=alert]')?.textContent).toContain('Too many failed attempts');
  });

  it('loads the app again at the library after login', async () => {
    await submit('right', 204);
    expect(load).toHaveBeenCalledExactlyOnceWith('/');
    expect(el().querySelector('[role=alert]')).toBeNull();
  });

  it('submits a password from the slot above the field through its own login', async () => {
    const extras = fixture.debugElement.query(By.directive(LoginExtrasComponent)).componentInstance as LoginExtrasComponent;
    const input = el().querySelector('input[type=password]') as HTMLInputElement;
    const submit = vi.spyOn(fixture.componentInstance, 'submit');
    extras.submitWith.emit('from-slot');
    await fixture.whenStable();
    expect(submit).toHaveBeenCalledOnce();
    expect(input.value).toBe('from-slot');
    const req = http.expectOne('/api/auth/login');
    expect(req.request.body).toEqual({ password: 'from-slot' });
    req.flush(null, { status: 401, statusText: '401' });
    await vi.waitFor(() => expect(el().querySelector('[role=alert]')?.textContent).toContain('Wrong password'));
    expect(input.value).toBe('');
  });

  it('stays on the page after a wrong password', async () => {
    await submit('nope', 401);
    expect(load).not.toHaveBeenCalled();
  });
});
