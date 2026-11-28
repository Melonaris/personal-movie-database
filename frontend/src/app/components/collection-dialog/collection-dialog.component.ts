import { ChangeDetectionStrategy, Component, inject, input, output } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogConfig, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { Collection, CollectionUpdateRequest } from '../../models/collection.model';
import { collectionChanges, CollectionFormValue } from '../../utils/collection-form';
import { CollectionFormComponent } from '../collection-form/collection-form.component';

/** What the edit dialog needs: the collection and every collection the session sees (the parents to choose from). */
export interface CollectionDialogData {
  collection: Collection;
  collections: Collection[];
}

/** The dialog's heading and accessible name: `Edit "Marvel"`. */
export function collectionDialogHeading(collection: Collection): string {
  return `Edit "${collection.name}"`;
}

/**
 * The config an opener passes to `MatDialog.open`: a centred 440 px dialog, full screen at 599 px and below (the global
 * `collection-dialog` panel rules), the first field focused, the focus back on the opener afterwards.
 */
export function collectionDialogConfig(data: CollectionDialogData): MatDialogConfig<CollectionDialogData> {
  return {
    data,
    panelClass: 'collection-dialog',
    width: '440px',
    maxWidth: 'calc(100vw - 32px)',
    ariaLabel: collectionDialogHeading(data.collection),
    autoFocus: 'first-tabbable',
    restoreFocus: true,
  };
}

/**
 * The edit dialog of a collection (docs/plan.md → Feature 20 "Edit"): `collection-form` in a Material dialog, Cancel ·
 * Save, with no Hidden switch (a collection's flag is chosen at creation only). Only the changed fields go out:
 * Save emits them (`saved`, an empty form just closes) and the opener saves, showing the server's field errors here
 * (`errors`) and closing the dialog when it worked. Its collections are the dialog data (Material's way of handing a
 * dialog its input).
 */
@Component({
  selector: 'app-collection-dialog',
  imports: [MatDialogModule, CollectionFormComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-dialog.component.html',
  styleUrl: './collection-dialog.component.scss',
})
export class CollectionDialogComponent {
  private readonly ref = inject<MatDialogRef<CollectionDialogComponent>>(MatDialogRef);
  protected readonly data = inject<CollectionDialogData>(MAT_DIALOG_DATA);
  protected readonly heading = collectionDialogHeading(this.data.collection);

  /** The server's field errors (key → message) for the last save. */
  readonly errors = input<Readonly<Record<string, string>>>({});
  /** A save runs. */
  readonly busy = input(false);
  /** What changed, for the opener to save. */
  readonly saved = output<CollectionUpdateRequest>();

  protected submit(value: CollectionFormValue): void {
    const changes = collectionChanges(this.data.collection, value);
    if (Object.keys(changes).length === 0) this.ref.close();
    else this.saved.emit(changes);
  }

  protected cancel(): void {
    this.ref.close();
  }
}
