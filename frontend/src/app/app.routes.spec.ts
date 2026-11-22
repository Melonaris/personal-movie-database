import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { routes } from './app.routes';
import { AuthService } from './services/auth.service';

/** The pages step 17 removed lead to the library views that replace them (plan.md → Feature 8, "Old routes"). */
describe('old routes', () => {
  let router: Router;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { ensureChecked: async () => true } },
      ],
    });
    router = TestBed.inject(Router);
    http = TestBed.inject(HttpTestingController);
  });

  async function goTo(url: string): Promise<string> {
    await router.navigateByUrl(url);
    return router.url;
  }

  it.each([
    ['/search', '/?panel=advanced'],
    ['/continue', '/?filter=watching'],
    ['/add', '/?add=1'],
  ])('%s redirects to %s', async (from, to) => {
    expect(await goTo(from)).toBe(to);
  });

  it('keeps the query parameters of the old URL', async () => {
    expect(await goTo('/continue?type=series')).toBe('/?type=series&filter=watching');
    expect(await goTo('/search?q=heat')).toBe('/?q=heat&panel=advanced');
    expect(await goTo('/add?q=heat')).toBe('/?q=heat&add=1');
  });

  it('the old routes are not pages of their own any more', () => {
    const paths = routes.filter((r) => r.component || r.loadComponent).map((r) => r.path);
    expect(paths).not.toContain('search');
    expect(paths).not.toContain('continue');
    expect(paths).not.toContain('add');
  });

  afterEach(() => {
    http.match(() => true);
  });
});
