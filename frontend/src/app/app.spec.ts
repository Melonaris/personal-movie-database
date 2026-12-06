import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { ComponentFixture, DeferBlockBehavior, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { Router, provideRouter } from '@angular/router';
import { App } from './app';
import { ShellExtrasComponent } from './components/shell-extras/shell-extras.component';
import { AuthService, SESSION_CHANNEL } from './services/auth.service';
import { PageLoadService } from './services/page-load.service';
import { RankingOverlayService } from './services/ranking-overlay.service';
import { CURRENT_YEAR } from './utils/app-info';
import { markLogin } from './utils/login-mark';
import { ShellExtrasService } from './services/shell-extras.service';

@Component({ template: '' })
class Stub {}

describe('App', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<App>;
  /** The browser's idle callbacks, held back so a spec decides when the deferred More menu loads on idle (R97). */
  let idleCallbacks: (() => void)[];

  beforeEach(async () => {
    idleCallbacks = [];
    vi.stubGlobal('requestIdleCallback', (cb: () => void) => idleCallbacks.push(cb));
    vi.stubGlobal('cancelIdleCallback', () => undefined);
    await TestBed.configureTestingModule({
      deferBlockBehavior: DeferBlockBehavior.Playthrough,
      imports: [App],
      providers: [
        provideRouter(
          ['', 'people', 'people/:id', 'genres', 'tags', 'collections', 'collections/:id', 'studios', 'tasks', 'trash', 'export', 'import', 'entries/:id'].map((path) => ({
            path,
            component: Stub,
          })),
        ),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: PageLoadService, useValue: { load: vi.fn(), reload: vi.fn() } },
        { provide: SESSION_CHANNEL, useValue: null },
        { provide: CURRENT_YEAR, useValue: 2031 },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
    sessionStorage.clear();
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
    // the login rounds (step 23.8) have their own specs below
    vi.spyOn(TestBed.inject(RankingOverlayService), 'openAfterLogin').mockResolvedValue(0);
    fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    tasksRequest().flush({ fields: [], items: [], total, page: 0, size: 1 });
    await fixture.whenStable();
  }

  const more = () => el().querySelector('.nav-more') as HTMLButtonElement;
  const realMore = () => el().querySelector('nav app-more-menu .nav-more') as HTMLButtonElement | null;
  const menu = () => document.querySelector('.mat-mdc-menu-panel') as HTMLElement | null;
  /** The browser is idle: the deferred More menu loads. */
  async function idle() {
    idleCallbacks.splice(0).forEach((cb) => cb());
    await vi.waitFor(() => expect(realMore()).not.toBeNull());
    await fixture.whenStable();
  }

  it('should create the app', () => {
    fixture = TestBed.createComponent(App);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('shows a footer with the version and the year from the clock, also on the login page', async () => {
    fixture = TestBed.createComponent(App);
    http.expectOne('/version.json').flush({ version: '2.3.4' });
    await fixture.whenStable();
    const footer = el().querySelector('footer.app-footer') as HTMLElement;
    expect(footer).not.toBeNull();
    expect(footer.querySelector('.footer-version')?.textContent?.trim()).toBe('v2.3.4');
    expect(footer.querySelector('.footer-copyright')?.textContent?.trim()).toBe('© 2031');
    // logged out the changelog can't load, so the version is no link
    expect(footer.querySelector('a.footer-version')).toBeNull();
  });

  it('makes the footer version a link to the changelog once logged in', async () => {
    await loggedIn();
    http.match('/version.json').forEach((r) => r.flush({ version: '2.3.4' }));
    await fixture.whenStable();
    const link = el().querySelector('footer.app-footer a.footer-version') as HTMLAnchorElement;
    expect(link).not.toBeNull();
    expect(link.getAttribute('href')).toBe('/changelog');
    expect(link.textContent?.trim()).toBe('v2.3.4');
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
    it('has Library, Actors (step 22), Genres, Tags, Tasks, More and Logout, and none of the old links', async () => {
      await loggedIn();
      const items = [...el().querySelectorAll('nav a, nav button, button.logout')].map((e) => e.textContent?.trim());
      expect(items).toEqual(['Library', 'Actors', 'Genres', 'Tags', 'Tasks', 'More arrow_drop_down', 'Logout']);
      for (const gone of ['Continue watching', 'Search', 'Add', 'Trash', 'Export', 'Import']) {
        expect(text()).not.toContain(gone);
      }
      expect((el().querySelector('.nav-library') as HTMLElement).getAttribute('href')).toBe('/');
      expect((el().querySelector('.nav-tasks') as HTMLElement).getAttribute('href')).toBe('/tasks');
      expect((el().querySelector('.nav-actors') as HTMLElement).getAttribute('href')).toBe('/people');
    });
  });

  describe('the slot before the spacer (app-shell-extras)', () => {
    const slot = () => fixture.debugElement.query(By.directive(ShellExtrasComponent));

    it('sits in the toolbar before the spacer and gets whether a session is logged in', async () => {
      fixture = TestBed.createComponent(App);
      await fixture.whenStable();
      expect(el().querySelector('mat-toolbar app-shell-extras + .spacer')).not.toBeNull();
      expect((slot().componentInstance as ShellExtrasComponent).loggedIn()).toBe(false);
      fixture.destroy();
      await loggedIn();
      expect((slot().componentInstance as ShellExtrasComponent).loggedIn()).toBe(true);
    });

    it('hands every id the slot emits to ShellExtrasService.run', async () => {
      const run = vi.spyOn(TestBed.inject(ShellExtrasService), 'run').mockResolvedValue();
      await loggedIn();
      const extras = slot().componentInstance as ShellExtrasComponent;
      extras.run.emit('first');
      extras.run.emit('second');
      expect(run.mock.calls).toEqual([['first'], ['second']]);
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

    it('counts the actors that need a picture too (step 25), and says both to a screen reader', async () => {
      await loggedIn(3);
      const actors = http.expectOne((r) => r.url === '/api/people/picture-tasks');
      expect(actors.request.params.get('size')).toBe('1');
      actors.flush({ items: [], total: 4, page: 0, size: 1 });
      await fixture.whenStable();
      expect(badge()?.textContent?.trim()).toBe('7');
      expect(el().querySelector('.nav-tasks .sr-only')?.textContent?.trim()).toBe(
        ', 3 entries need input, 4 actors need a picture',
      );
    });

    it('shows the badge for actor tasks alone', async () => {
      await loggedIn(0);
      http
        .expectOne((r) => r.url === '/api/people/picture-tasks')
        .flush({ items: [], total: 1, page: 0, size: 1 });
      await fixture.whenStable();
      expect(badge()?.textContent?.trim()).toBe('1');
      expect(el().querySelector('.nav-tasks .sr-only')?.textContent?.trim()).toBe(', 1 actor needs a picture');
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

  describe('More (components/more-menu has the menu itself, deferred: review R97)', () => {
    it('is in the bar as a menu button: first the stand-in, the menu once the browser is idle', async () => {
      await loggedIn();
      expect(realMore()).toBeNull();
      expect(menu()).toBeNull();
      expect(el().querySelector('nav > .nav-more')).toBe(more());
      expect(more().textContent?.replace(/\s+/g, ' ').trim()).toBe('More arrow_drop_down');
      expect(more().getAttribute('aria-haspopup')).toBe('menu');
      expect(more().getAttribute('aria-expanded')).toBe('false');
      await idle();
      expect(el().querySelectorAll('.nav-more').length).toBe(1);
      expect(more()).toBe(realMore());
      expect(more().textContent?.replace(/\s+/g, ' ').trim()).toBe('More arrow_drop_down');
      expect(more().getAttribute('aria-haspopup')).toBe('menu');
    });

    it('is highlighted while Studios & Networks, Trash, Export or Import is the active route, the stand-in too', async () => {
      await loggedIn();
      const router = TestBed.inject(Router);
      const visit = async (url: string) => {
        await router.navigateByUrl(url);
        await fixture.whenStable();
        tasksRequest().flush({ fields: [], items: [], total: 0, page: 0, size: 1 });
        await fixture.whenStable();
      };
      expect(more().classList.contains('active')).toBe(false);
      await visit('/trash');
      expect(realMore()).toBeNull();
      expect(more().classList.contains('active')).toBe(true);
      await idle();
      expect(more().classList.contains('active')).toBe(true);
      for (const url of ['/collections', '/collections/abc', '/studios', '/export', '/import']) {
        await visit(url);
        expect(more().classList.contains('active'), url).toBe(true);
      }
      await visit('/tasks');
      expect(more().classList.contains('active')).toBe(false);
    });

    // (once the menu's code is loaded, the first hover or focus swaps the stand-in at once; what the stand-in records
    // while the code still loads, a click included, is replayed by the menu: more-menu.component.spec.ts)
    it('the focus on the stand-in loads the menu and stays on More, closed', async () => {
      await loggedIn();
      more().focus();
      await vi.waitFor(() => expect(realMore()).not.toBeNull());
      await fixture.whenStable();
      expect(document.activeElement).toBe(realMore());
      expect(menu()).toBeNull();
    });

    it('a mouse over the stand-in loads the menu and opens it like a hover, the focus left alone', async () => {
      await loggedIn();
      const search = document.createElement('input');
      document.body.appendChild(search);
      search.focus();
      more().dispatchEvent(Object.assign(new Event('pointerenter'), { pointerType: 'mouse' }));
      more().dispatchEvent(new MouseEvent('mouseenter'));
      await vi.waitFor(() => expect(menu()).not.toBeNull());
      expect(document.activeElement).toBe(search);
      search.remove();
    });

    it('a mouse that left the stand-in before the menu loaded opens nothing', async () => {
      await loggedIn();
      const pointer = (type: string) => more().dispatchEvent(Object.assign(new Event(type), { pointerType: 'mouse' }));
      pointer('pointerenter');
      pointer('pointerleave');
      await new Promise((r) => setTimeout(r));
      await idle();
      expect(menu()).toBeNull();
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

  it('Actors is highlighted on the Actors page, with its query, and on a person page (step 22)', async () => {
    await loggedIn();
    const router = TestBed.inject(Router);
    const actors = () => el().querySelector('.nav-actors')!.classList.contains('active');
    for (const url of ['/people', '/people?q=val&sort=entries', '/people/p1']) {
      await router.navigateByUrl(url);
      await fixture.whenStable();
      // the badge is loaded again only when the path changes
      http
        .match((r) => r.url === '/api/tasks')
        .forEach((r) => r.flush({ fields: [], items: [], total: 0, page: 0, size: 1 }));
      await fixture.whenStable();
      fixture.detectChanges();
      expect(actors(), url).toBe(true);
      expect(el().querySelector('.nav-library')!.classList.contains('active'), url).toBe(false);
    }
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

  describe("the ranking's login rounds (step 23.8)", () => {
    function spyRounds() {
      return vi.spyOn(TestBed.inject(RankingOverlayService), 'openAfterLogin').mockResolvedValue(0);
    }

    it('a page loaded right after a login in this tab opens them once the session is confirmed', async () => {
      const rounds = spyRounds();
      const auth = TestBed.inject(AuthService);
      const login = auth.login('pw');
      http.expectOne('/api/auth/login').flush(null, { status: 204, statusText: 'No Content' });
      await login;
      fixture = TestBed.createComponent(App);
      await fixture.whenStable();
      expect(rounds).toHaveBeenCalledTimes(1);
      // only once, also when the session state changes again
      tasksRequest().flush({ fields: [], items: [], total: 0, page: 0, size: 1 });
      await fixture.whenStable();
      expect(rounds).toHaveBeenCalledTimes(1);
    });

    it('a page loaded without a login in this tab (a reload, another tab) asks nothing', async () => {
      const rounds = spyRounds();
      fixture = TestBed.createComponent(App);
      await fixture.whenStable();
      const check = TestBed.inject(AuthService).check().subscribe();
      http.expectOne('/api/auth/session').flush({});
      await fixture.whenStable();
      tasksRequest().flush({ fields: [], items: [], total: 0, page: 0, size: 1 });
      expect(rounds).not.toHaveBeenCalled();
      check.unsubscribe();
    });

    it('a mark without a session is forgotten', async () => {
      const rounds = spyRounds();
      markLogin();
      fixture = TestBed.createComponent(App);
      await fixture.whenStable();
      const check = TestBed.inject(AuthService).check().subscribe();
      http.expectOne('/api/auth/session').flush(null, { status: 401, statusText: 'Unauthorized' });
      await fixture.whenStable();
      expect(rounds).not.toHaveBeenCalled();
      expect(sessionStorage.length).toBe(0);
      check.unsubscribe();
    });
  });
});
