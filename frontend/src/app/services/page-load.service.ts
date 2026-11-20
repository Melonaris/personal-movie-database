import { DOCUMENT } from '@angular/common';
import { Injectable, inject } from '@angular/core';

/**
 * Loads a URL as a new page. The server picks the frontend build for the session on every page load, so after the
 * session changed (login, logout, expired) the app is loaded again and nothing of the previous build stays in memory
 * (docs/architecture.md → "Normal and full build"). Specs replace this service.
 */
@Injectable({ providedIn: 'root' })
export class PageLoadService {
  private readonly document = inject(DOCUMENT);

  load(url: string): void {
    this.document.location.assign(url);
  }
}
