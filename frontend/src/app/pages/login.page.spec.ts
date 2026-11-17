import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { LoginPage } from './login.page';

describe('LoginPage', () => {
  let fixture: ComponentFixture<LoginPage>;
  let http: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      imports: [LoginPage],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(LoginPage);
    await fixture.whenStable();
  });

  afterEach(() => http.verify());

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
    if (status === 204) {
      (await vi.waitFor(() => http.expectOne('/api/fields'))).flush([]);
    }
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

  it('goes to the library after login', async () => {
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    await submit('right', 204);
    expect(navigate).toHaveBeenCalledWith('/');
    expect(el().querySelector('[role=alert]')).toBeNull();
  });
});
