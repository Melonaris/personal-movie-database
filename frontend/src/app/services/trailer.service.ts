import { Injectable, inject } from '@angular/core';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { TrailerDialogComponent, TrailerDialogData } from '../components/trailer-dialog/trailer-dialog.component';
import { isTrailerKey } from '../utils/trailer-link';

/**
 * Opens the trailer overlay (step 16). Components never open it themselves (they only emit the key); the pages call
 * this. Nothing opens for anything that isn't a YouTube key.
 */
@Injectable({ providedIn: 'root' })
export class TrailerService {
  private readonly dialog = inject(MatDialog);

  open(key: string | null | undefined): MatDialogRef<TrailerDialogComponent> | null {
    if (!isTrailerKey(key)) {
      return null;
    }
    return this.dialog.open<TrailerDialogComponent, TrailerDialogData>(TrailerDialogComponent, {
      data: { key },
      width: '960px',
      maxWidth: 'calc(100vw - 32px)',
      ariaLabel: 'Trailer',
      autoFocus: 'dialog',
      restoreFocus: true,
    });
  }
}
