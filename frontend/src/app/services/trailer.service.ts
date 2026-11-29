import { DOCUMENT } from '@angular/common';
import { Injectable, inject } from '@angular/core';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import {
  TrailerDialogComponent,
  TrailerDialogData,
  trailerHeading,
} from '../components/trailer-dialog/trailer-dialog.component';
import { trailerSite, watchUrl } from '../utils/trailer-link';

/**
 * Plays a trailer (step 16, Dailymotion since step 29.7). Components never play it themselves (they only emit the
 * key); the pages call this. A YouTube key opens the in-app overlay. A Dailymotion key (`dailymotion:<id>`) opens
 * Dailymotion's own video page in a new tab (Dailymotion's embed answers 403 without a paid Player ID, plan.md ->
 * Feature 21); that happens synchronously inside the click, so popup blockers allow it, and the page starts by
 * itself unless the browser blocks autoplay (not worked around). Nothing opens for anything that isn't a stored key.
 */
@Injectable({ providedIn: 'root' })
export class TrailerService {
  private readonly dialog = inject(MatDialog);
  private readonly document = inject(DOCUMENT);

  /**
   * Plays `key`; `title` (the entry's or TMDB's) names the overlay. Returns the overlay for a YouTube key, null for
   * a Dailymotion key (a new tab) and for anything that is no key.
   */
  open(key: string | null | undefined, title?: string | null): MatDialogRef<TrailerDialogComponent> | null {
    const site = trailerSite(key);
    if (site === 'DAILYMOTION') {
      this.document.defaultView?.open(watchUrl(key as string), '_blank', 'noopener,noreferrer');
      return null;
    }
    if (site !== 'YOUTUBE') {
      return null;
    }
    return this.dialog.open<TrailerDialogComponent, TrailerDialogData>(TrailerDialogComponent, {
      data: { key: key as string, title: title ?? undefined },
      width: '960px',
      maxWidth: 'calc(100vw - 32px)',
      ariaLabel: trailerHeading(title),
      autoFocus: 'dialog',
      restoreFocus: true,
    });
  }
}
