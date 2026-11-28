import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogConfig, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { Collection, CollectionSubject } from '../../models/collection.model';
import { createProperties, fittingCollections } from '../../utils/collection-flag';
import { CollectionPickerComponent } from '../collection-picker/collection-picker.component';

/** What the Add to collection… dialog needs. */
export interface CollectionPickDialogData {
  /** The entry's or collection's name, for the heading. */
  name: string;
  /** What is added: an entry or a collection, and the object carrying its flag (the full build keeps hidden and normal collections apart). */
  subject: CollectionSubject;
  /** Every collection the session sees. */
  collections: Collection[];
  /** Ids not offered (a collection's own descendants and itself, the ones the item is already in). */
  exclude?: readonly string[];
}

/**
 * What the dialog closes with: an existing collection, or a new one by name. The opener does the calls: PUT for an
 * existing one, or a POST that creates the collection with the item as its first member, `properties` (the item's
 * flag in the full build) added to the request.
 */
export type CollectionPickResult =
  | { kind: 'existing'; collection: Collection }
  | { kind: 'new'; name: string; properties: Record<string, unknown> };

/** The dialog's heading and accessible name: `Add "Dune" to a collection`. */
export function collectionPickHeading(name: string): string {
  return `Add "${name}" to a collection`;
}

/** The config an opener passes to `MatDialog.open`: the same centred 440 px dialog as the edit dialog. */
export function collectionPickDialogConfig(data: CollectionPickDialogData): MatDialogConfig<CollectionPickDialogData> {
  return {
    data,
    panelClass: 'collection-dialog',
    width: '440px',
    maxWidth: 'calc(100vw - 32px)',
    ariaLabel: collectionPickHeading(data.name),
    autoFocus: 'first-tabbable',
    restoreFocus: true,
  };
}

/**
 * The Add to collection… dialog (docs/plan.md → Feature 20 "Add to collection…"): an open `collection-picker` with
 * `New collection "x"` when no name matches, offering only the collections the item fits (`utils/collection-flag`).
 * Picking one closes the dialog with the {@link CollectionPickResult}; the opener makes the calls. Its data is the
 * dialog data (Material's way of handing a dialog its input).
 */
@Component({
  selector: 'app-collection-pick-dialog',
  imports: [MatDialogModule, MatButtonModule, CollectionPickerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-pick-dialog.component.html',
  styleUrl: './collection-pick-dialog.component.scss',
})
export class CollectionPickDialogComponent {
  private readonly ref = inject<MatDialogRef<CollectionPickDialogComponent, CollectionPickResult>>(MatDialogRef);
  private readonly data = inject<CollectionPickDialogData>(MAT_DIALOG_DATA);

  protected readonly heading = collectionPickHeading(this.data.name);
  protected readonly offered = computed(() => fittingCollections(this.data.collections, this.data.subject));
  protected readonly exclude = this.data.exclude ?? [];
  protected readonly text = signal('');

  protected pick(collection: Collection): void {
    this.ref.close({ kind: 'existing', collection });
  }

  protected create(name: string): void {
    this.ref.close({ kind: 'new', name, properties: createProperties(this.data.subject) });
  }

  protected cancel(): void {
    this.ref.close();
  }
}
