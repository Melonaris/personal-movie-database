import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { Observable, map } from 'rxjs';
import { closeGuard } from '../../utils/dialog-close';

/** One answer of a confirmation: what it returns and its button's text; one `primary` answer is the filled button. */
export interface ConfirmAnswer {
  value: string;
  label: string;
  primary?: boolean;
}

/**
 * A confirmation (step 28.16, docs/plan.md → Feature 20 "Closing dialogs"): a title, a sentence, an optional list
 * (what would be lost) and its answers, left to right. `safe` is the answer of closing it any other way (Escape, a
 * click beside it): always the one that loses nothing.
 */
export interface ConfirmDialogData {
  title: string;
  message: string;
  items?: readonly string[];
  answers: readonly ConfirmAnswer[];
  safe: string;
}

/** The question before a form with changes closes (the edit dialog, the edit sheet; step 28.16). */
export const DISCARD_CHANGES: ConfirmDialogData = {
  title: 'Discard your changes?',
  message: 'What you changed is not saved.',
  answers: [
    { value: 'discard', label: 'Discard' },
    { value: 'keep', label: 'Keep editing', primary: true },
  ],
  safe: 'keep',
};

/** Opens a confirmation over whatever is open and answers with the chosen value (`safe` when closed otherwise). */
export function askConfirm(dialog: MatDialog, data: ConfirmDialogData): Observable<string> {
  return dialog
    .open<ConfirmDialogComponent, ConfirmDialogData, string>(ConfirmDialogComponent, {
      data,
      width: '420px',
      maxWidth: 'calc(100vw - 32px)',
      autoFocus: 'dialog',
      restoreFocus: true,
      ariaLabel: data.title,
      role: 'alertdialog',
    })
    .afterClosed()
    .pipe(map((value) => value ?? data.safe));
}

/**
 * The content of a confirmation (`askConfirm`): dialog content that calls no service, like `collection-pick-dialog`.
 * Its Escape and backdrop go through the shared close guard and answer `safe`.
 */
@Component({
  selector: 'app-confirm-dialog',
  imports: [MatButtonModule, MatDialogModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './confirm-dialog.component.html',
  styleUrl: './confirm-dialog.component.scss',
})
export class ConfirmDialogComponent {
  private readonly ref = inject<MatDialogRef<ConfirmDialogComponent, string>>(MatDialogRef);
  protected readonly data = inject<ConfirmDialogData>(MAT_DIALOG_DATA);

  constructor() {
    closeGuard(this.ref, () => this.answer(this.data.safe));
  }

  protected answer(value: string): void {
    this.ref.close(value);
  }
}
