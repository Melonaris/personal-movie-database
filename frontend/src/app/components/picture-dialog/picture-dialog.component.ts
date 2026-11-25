import { ChangeDetectionStrategy, Component, inject, input, output } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { Person } from '../../models/cast.model';
import { PictureEditorComponent } from '../picture-editor/picture-editor.component';

/** The actor whose picture the dialog sets or changes. */
export interface PictureDialogData {
  person: Person;
}

/** The dialog's heading and accessible name: "Picture of Val Kilmer". */
export function pictureDialogHeading(person: Person): string {
  return `Picture of ${person.name}`;
}

/**
 * The Actors page's picture dialog (step 22, plan.md → Feature 13 "Context menu"): a small Material dialog with the
 * picture input of decision D3 (`components/picture-editor`: Use TMDB photo, your own image URL, Keep empty / Cancel,
 * Save). Its actor is the dialog data (Material's way of handing a dialog its input); it emits the chosen URL and the
 * page saves it, showing the server's error here (`error`) and closing the dialog when it worked. Cancel closes it.
 */
@Component({
  selector: 'app-picture-dialog',
  imports: [MatDialogModule, PictureEditorComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './picture-dialog.component.html',
  styleUrl: './picture-dialog.component.scss',
})
export class PictureDialogComponent {
  private readonly ref = inject<MatDialogRef<PictureDialogComponent>>(MatDialogRef);
  protected readonly person = inject<PictureDialogData>(MAT_DIALOG_DATA).person;
  protected readonly heading = pictureDialogHeading(this.person);

  /** The server's message for the last save, if it failed. */
  readonly error = input<string | null>(null);
  /** A save runs. */
  readonly busy = input(false);
  /** The URL the user chose (TMDB's photo or the own URL); the page saves it. */
  readonly chosen = output<string>();

  protected cancel(): void {
    this.ref.close();
  }
}
