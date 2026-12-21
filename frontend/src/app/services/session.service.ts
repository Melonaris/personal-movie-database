import { DOCUMENT } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { DestroyRef, Injectable, inject } from '@angular/core';
import { BUILD_ID } from '../utils/build-id';
import { PageLoadService } from './page-load.service';

/** Set while a page load that this service asked for has not proved itself yet (this tab only). */
export const RELOADED_KEY = 'pmdb.reloaded';

/**
 * Notices that the session is not the one this page was loaded with, and loads the page again. The app has no login of
 * its own (docs/architecture.md → "Login"): without a session the reverse proxy answers a page load with the login and an
 * API call with a 401, and every answer names the build that belongs to the session (`X-Build`).
 *
 * No reload loops: a page loads itself again once, and again only after an answer that fits this page. So where loading
 * again doesn't help (the frontend's development server without a login) the page just stays.
 */
@Injectable({ providedIn: 'root' })
export class SessionService {
  private readonly http = inject(HttpClient);
  private readonly page = inject(PageLoadService);
  private readonly document = inject(DOCUMENT);
  /** True once this page started loading again. */
  private leaving = false;

  constructor() {
    // a tab that comes back to the front asks whether its session is still the same (`answered`, `ended`)
    const onVisible = () => {
      if (this.document.visibilityState === 'visible') {
        this.http.get('/api/version').subscribe({ error: () => undefined });
      }
    };
    this.document.addEventListener('visibilitychange', onVisible);
    inject(DestroyRef).onDestroy(() => this.document.removeEventListener('visibilitychange', onVisible));
  }

  /** The server answered and named the session's build (null: the answer names none). */
  answered(build: string | null): void {
    if (build === BUILD_ID) this.mark(false);
    else if (build !== null) this.reloadOnce();
  }

  /** The server answered 401: the session is over. The page load leads to the login, and back here afterwards. */
  ended(): void {
    this.reloadOnce();
  }

  /**
   * A page of this app failed to load after the tab had shown one (review R53): its file is gone for this session or for
   * this version of the app.
   */
  pageFailedToLoad(): void {
    this.reloadOnce();
  }

  private reloadOnce(): void {
    if (this.leaving || this.marked()) return;
    this.leaving = true;
    this.mark(true);
    this.page.reload();
  }

  private marked(): boolean {
    try {
      return sessionStorage.getItem(RELOADED_KEY) !== null;
    } catch {
      return true; // no storage, no way to notice a loop: the user loads the page
    }
  }

  private mark(on: boolean): void {
    try {
      if (on) sessionStorage.setItem(RELOADED_KEY, '1');
      else sessionStorage.removeItem(RELOADED_KEY);
    } catch {
      // see marked()
    }
  }
}
