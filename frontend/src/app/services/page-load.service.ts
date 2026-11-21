import { DOCUMENT } from '@angular/common';
import { Injectable, inject } from '@angular/core';

/**
 * Loads a URL as a new page. The server picks the frontend build for the session on every page load, so after the
 * session changed (login, logout, expired; here or in another tab) the app is loaded again and nothing of the previous
 * build stays in memory (docs/architecture.md → "Normal and full build"). Specs replace this service.
 */
@Injectable({ providedIn: 'root' })
export class PageLoadService {
  private readonly document = inject(DOCUMENT);

  load(url: string): void {
    this.document.location.assign(url);
  }

  /**
   * Loads the current page again. The login page loads the library instead: with a session that is where a login
   * leads, and without one the guard sends the tab back to the login.
   */
  reload(): void {
    const location = this.document.location;
    if (location.pathname === '/login') {
      location.assign('/');
    } else {
      location.reload();
    }
  }
}
