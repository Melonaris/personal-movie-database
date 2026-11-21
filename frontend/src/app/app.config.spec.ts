import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { appConfig } from './app.config';
import { AuthService, SESSION_CHANNEL } from './services/auth.service';
import { PageLoadService } from './services/page-load.service';

@Component({ template: '' })
class StubPage {}

/** What a lazy route does when its file is gone (e.g. a file of another build: the server answers it with a 404). */
const missingFile = () => Promise.reject(new TypeError('Failed to fetch dynamically imported module'));

describe('appConfig: a page that fails to load (review R53)', () => {
  let router: Router;
  let load: ReturnType<typeof vi.fn>;
  let reload: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    load = vi.fn();
    reload = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        ...appConfig.providers,
        provideHttpClientTesting(),
        { provide: PageLoadService, useValue: { load, reload } },
        { provide: SESSION_CHANNEL, useValue: null },
      ],
    });
    router = TestBed.inject(Router);
    // The app's router with its features, but routes without guards or real pages.
    router.resetConfig([
      { path: '', component: StubPage },
      { path: 'gone', loadComponent: missingFile },
      { path: 'also-gone', loadComponent: missingFile },
    ]);
  });

  it('loads the page again when a later page fails to load', async () => {
    expect(await router.navigateByUrl('/')).toBe(true);

    await expect(router.navigateByUrl('/gone')).rejects.toThrow(TypeError);

    expect(reload).toHaveBeenCalledOnce();
    expect(load).not.toHaveBeenCalled();
  });

  it('loads the page again only once, however often a page fails to load', async () => {
    await router.navigateByUrl('/');

    await expect(router.navigateByUrl('/gone')).rejects.toThrow(TypeError);
    await expect(router.navigateByUrl('/also-gone')).rejects.toThrow(TypeError);
    await expect(router.navigateByUrl('/gone')).rejects.toThrow(TypeError);

    expect(reload).toHaveBeenCalledOnce();
  });

  it('loads nothing when the first page of a freshly loaded page fails (no loop across page loads)', async () => {
    await expect(router.navigateByUrl('/gone')).rejects.toThrow(TypeError);

    expect(reload).not.toHaveBeenCalled();
    expect(load).not.toHaveBeenCalled();
  });

  it('loads nothing more when the page is already being replaced', async () => {
    await router.navigateByUrl('/');
    TestBed.inject(AuthService).sessionEnded();

    await expect(router.navigateByUrl('/gone')).rejects.toThrow(TypeError);

    expect(load).toHaveBeenCalledExactlyOnceWith('/login');
    expect(reload).not.toHaveBeenCalled();
  });
});
