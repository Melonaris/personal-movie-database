import { DOCUMENT } from '@angular/common';
import { Injectable, inject } from '@angular/core';

/**
 * Loads the current page again. The server picks the frontend build for the session on every page load, so when the
 * session changed the app is loaded again and nothing of the previous build stays in memory (docs/architecture.md →
 * "Normal and full build"). Specs replace this service.
 */
@Injectable({ providedIn: 'root' })
export class PageLoadService {
  private readonly document = inject(DOCUMENT);

  reload(): void {
    this.document.location.reload();
  }
}
