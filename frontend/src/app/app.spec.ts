import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { AuthService, SESSION_CHANNEL } from './services/auth.service';
import { PageLoadService } from './services/page-load.service';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: PageLoadService, useValue: { load: vi.fn(), reload: vi.fn() } },
        { provide: SESSION_CHANNEL, useValue: null },
      ],
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('shows only the login link while logged out', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('Login');
    expect(text).not.toContain('Trash');
  });

  it('shows the navigation and logout once logged in', async () => {
    const auth = TestBed.inject(AuthService);
    const http = TestBed.inject(HttpTestingController);
    const login = auth.login('pw');
    http.expectOne('/api/auth/login').flush(null, { status: 204, statusText: 'No Content' });
    await login;
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    for (const label of ['Library', 'Continue watching', 'Add', 'Search', 'Tasks', 'Trash', 'Export', 'Import', 'Logout']) {
      expect(text).toContain(label);
    }
  });
});
