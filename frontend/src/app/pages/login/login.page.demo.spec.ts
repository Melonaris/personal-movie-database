import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SESSION_CHANNEL } from '../../services/auth.service';
import { PageLoadService } from '../../services/page-load.service';
import { EXTRAS_BUILD } from '../../testing/extras-variant';
import { LoginPage } from './login.page';

// The demo variant's cases (`ng test --configuration demo`); skipped in the normal and full variants.
describe.runIf(EXTRAS_BUILD)('LoginPage with the demo buttons', () => {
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

  async function press(selector: string, status: number, password: string) {
    const submit = vi.spyOn(fixture.componentInstance, 'submit');
    const input = el().querySelector('input[type=password]') as HTMLInputElement;
    (el().querySelector(selector) as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(submit).toHaveBeenCalledOnce();
    expect(input.value).toBe(password);
    const req = http.expectOne('/api/auth/login');
    expect(req.request.body).toEqual({ password });
    req.flush(null, { status, statusText: String(status) });
    await fixture.whenStable();
  }

  it('Normal: fills the field and logs in with the normal password', async () => {
    await press('.demo-normal', 204, 'demo-normal');
    await vi.waitFor(() => expect(load).toHaveBeenCalledExactlyOnceWith('/'));
  });

  it('Full (hidden): fills the field and logs in with the full password', async () => {
    await press('.demo-full', 204, 'demo-full');
    await vi.waitFor(() => expect(load).toHaveBeenCalledExactlyOnceWith('/'));
  });

  it('Unauthenticated: the wrong password shows the normal error', async () => {
    await press('.demo-wrong', 401, 'wrong-password');
    await vi.waitFor(() => expect(el().querySelector('[role=alert]')?.textContent).toContain('Wrong password'));
    expect(load).not.toHaveBeenCalled();
  });

  it('Unauthenticated: the rate limit shows the normal message', async () => {
    await press('.demo-wrong', 429, 'wrong-password');
    await vi.waitFor(() => expect(el().querySelector('[role=alert]')?.textContent).toContain('Too many failed attempts'));
  });
});
