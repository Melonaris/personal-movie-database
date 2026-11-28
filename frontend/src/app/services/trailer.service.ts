import { Injectable, inject } from '@angular/core';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import {
  TrailerDialogComponent,
  TrailerDialogData,
  trailerHeading,
} from '../components/trailer-dialog/trailer-dialog.component';
import { isTrailerKey } from '../utils/trailer-link';

/**
 * Opens the trailer overlay (step 16). Components never open it themselves (they only emit the key); the pages call
 * this. Nothing opens for anything that isn't a stored trailer key (a YouTube key or `dailymotion:<id>`).
 */
@Injectable({ providedIn: 'root' })
export class TrailerService {
  private readonly dialog = inject(MatDialog);

  /** Plays `key`; `title` (the entry's or TMDB's) names the overlay. */
  open(key: string | null | undefined, title?: string | null): MatDialogRef<TrailerDialogComponent> | null {
    if (!isTrailerKey(key)) {
      return null;
    }
    return this.dialog.open<TrailerDialogComponent, TrailerDialogData>(TrailerDialogComponent, {
      data: { key, title: title ?? undefined },
      width: '960px',
      maxWidth: 'calc(100vw - 32px)',
      ariaLabel: trailerHeading(title),
      autoFocus: 'dialog',
      restoreFocus: true,
    });
  }
}
