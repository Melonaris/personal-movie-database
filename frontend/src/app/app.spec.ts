import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { App } from './app';
import { AuthService, SESSION_CHANNEL } from './services/auth.service';
import { PageLoadService } from './services/page-load.service';

@Component({ template: '' })
class Stub {}

describe('App', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<App>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideRouter(
          ['', 'tasks', 'trash', 'export', 'import', 'entries/:id'].map((path) => ({ path, component: Stub })),
        ),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: PageLoadService, useValue: { load: vi.fn(), reload: vi.fn() } },
        { provide: SESSION_CHANNEL, useValue: null },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    document.querySelectorAll('.cdk-overlay-container').forEach((c) => (c.innerHTML = ''));
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const text = () => el().textContent ?? '';
  const tasksRequest = () => http.expectOne((r) => r.url === '/api/tasks' && r.params.get('size') === '1');

  async function loggedIn(total = 0) {
    const auth = TestBed.inject(AuthService);
    const login = auth.login('pw');
    http.expectOne('/api/auth/login').flush(null, { status: 204, statusText: 'No Content' });
    await login;
    fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    tasksRequest().flush({ fields: [], items: [], total, page: 0, size: 1 });
    await fixture.whenStable();
  }

  const more = () => el().querySelector('.nav-more') as HTMLButtonElement;

  it('should create the app', () => {
    fixture = TestBed.createComponent(App);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('shows only the login link while logged out', async () => {
    fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    expect(text()).toContain('Login');
    expect(text()).not.toContain('Trash');
    expect(text()).not.toContain('Tasks');
    http.expectNone('/api/tasks');
  });

  it('the brand link has no aria-label that could differ from its visible text', async () => {
    fixture.detectChanges();
    const brand = el().querySelector('a.brand')!;
    expect(brand.hasAttribute('aria-label')).toBe(false);
    expect(brand.textContent).toContain('Movie Database');
    expect(brand.textContent).toContain('PMDB');
  });

  describe('the bar once logged in', () => {
    it('has Library, Tasks, More and Logout, and none of the old links', async () => {
      await loggedIn();
      const items = [...el().querySelectorAll('nav a, nav button, button.logout')].map((e) => e.textContent?.trim());
      expect(items).toEqual(['Library', 'Tasks', 'More arrow_drop_down', 'Logout']);
      for (const gone of ['Continue watching', 'Search', 'Add', 'Trash', 'Export', 'Import']) {
        expect(text()).not.toContain(gone);
      }
      expect((el().querySelector('.nav-library') as HTMLElement).getAttribute('href')).toBe('/');
      expect((el().querySelector('.nav-tasks') as HTMLElement).getAttribute('href')).toBe('/tasks');
    });
  });

  describe('the Tasks badge', () => {
    const badge = () => el().querySelector('.nav-tasks .task-badge') as HTMLElement | null;
    const absent = () => badge() === null;

    it('shows the number of entries with open tasks from /api/tasks', async () => {
      await loggedIn(4);
      expect(badge()?.textContent?.trim()).toBe('4');
      expect(absent()).toBe(false);
    });

    it('has no badge at 0', async () => {
      await loggedIn(0);
      expect(absent()).toBe(true);
      expect(el().querySelector('.nav-tasks')!.textContent).not.toContain('0');
    });

    it('is not loaded again when only the query changes (a filter, a page, the typed title)', async () => {
      await loggedIn(2);
      const router = TestBed.inject(Router);
      for (const url of ['/?q=alien', '/?q=alien&page=1', '/?q=alien&page=1#top', '/']) {
        await router.navigateByUrl(url);
        await fixture.whenStable();
        http.expectNone((r) => r.url === '/api/tasks');
      }
      expect(badge()?.textContent?.trim()).toBe('2');
      await router.navigateByUrl('/tasks?page=1');
      await fixture.whenStable();
      tasksRequest().flush({ fields: [], items: [], total: 5, page: 0, size: 1 });
      await fixture.whenStable();
      expect(badge()?.textContent?.trim()).toBe('5');
      await router.navigateByUrl('/tasks');
      await fixture.whenStable();
      http.expectNone((r) => r.url === '/api/tasks');
    });

    it('is loaded again after every route change', async () => {
      await loggedIn(2);
      await TestBed.inject(Router).navigateByUrl('/trash');
      await fixture.whenStable();
      tasksRequest().flush({ fields: [], items: [], total: 1, page: 0, size: 1 });
      await fixture.whenStable();
      expect(badge()?.textContent?.trim()).toBe('1');
      await TestBed.inject(Router).navigateByUrl('/');
      await fixture.whenStable();
      tasksRequest().flush({ fields: [], items: [], total: 0, page: 0, size: 1 });
      await fixture.whenStable();
      expect(absent()).toBe(true);
      expect(el().querySelector('.nav-tasks')!.textContent).not.toContain('0');
    });

    it('a failing request keeps the number it had', async () => {
      await loggedIn(3);
      await TestBed.inject(Router).navigateByUrl('/trash');
      await fixture.whenStable();
      tasksRequest().flush(null, { status: 500, statusText: 'Server Error' });
      await fixture.whenStable();
      expect(badge()?.textContent?.trim()).toBe('3');
    });

    it('describes itself for screen readers', async () => {
      await loggedIn(2);
      expect(el().querySelector('.nav-tasks .sr-only')?.textContent).toContain('2 entries need input');
      expect(el().querySelector('.nav-tasks .task-badge')?.getAttribute('aria-hidden')).toBe('true');
    });
  });

  describe('More (components/more-menu has the menu itself)', () => {
    it('is in the bar, as a menu button', async () => {
      await loggedIn();
      expect(el().querySelector('nav app-more-menu .nav-more')).not.toBeNull();
      expect(more().getAttribute('aria-haspopup')).toBe('menu');
    });

    it('is highlighted while Trash, Export or Import is the active route', async () => {
      await loggedIn();
      const router = TestBed.inject(Router);
      expect(more().classList.contains('active')).toBe(false);
      for (const url of ['/trash', '/export', '/import']) {
        await router.navigateByUrl(url);
        await fixture.whenStable();
        tasksRequest().flush({ fields: [], items: [], total: 0, page: 0, size: 1 });
        await fixture.whenStable();
        expect(more().classList.contains('active'), url).toBe(true);
      }
      await router.navigateByUrl('/tasks');
      await fixture.whenStable();
      tasksRequest().flush({ fields: [], items: [], total: 0, page: 0, size: 1 });
      await fixture.whenStable();
      expect(more().classList.contains('active')).toBe(false);
    });
  });

  it('Library and Tasks are highlighted on their own routes', async () => {
    await loggedIn();
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/tasks');
    await fixture.whenStable();
    tasksRequest().flush({ fields: [], items: [], total: 0, page: 0, size: 1 });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(el().querySelector('.nav-tasks')?.classList.contains('active')).toBe(true);
    expect(el().querySelector('.nav-library')?.classList.contains('active')).toBe(false);
  });

  it('Library stays highlighted while the library URL has a query or a fragment (R78)', async () => {
    await loggedIn();
    const router = TestBed.inject(Router);
    const library = () => el().querySelector('.nav-library')!.classList.contains('active');
    for (const url of ['/', '/?q=heat&filter=watching', '/?q=heat&filter=watching#top', '/?page=2&sort=added']) {
      await router.navigateByUrl(url);
      await fixture.whenStable();
      fixture.detectChanges();
      expect(library(), url).toBe(true);
    }
    await router.navigateByUrl('/tasks');
    await fixture.whenStable();
    tasksRequest().flush({ fields: [], items: [], total: 0, page: 0, size: 1 });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(library()).toBe(false);
  });
});
