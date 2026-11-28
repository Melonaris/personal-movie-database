import { ChangeDetectionStrategy, Component, computed, input, model, signal, viewChild } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { Collection } from '../../models/collection.model';
import { collectionProblem, fittingCollections } from '../../utils/collection-flag';
import { COLLECTIONS_MAX } from '../../utils/entry-collections';
import { CollectionPickerComponent } from '../collection-picker/collection-picker.component';

/** A chosen collection's chip. */
interface Chip {
  collection: Collection;
  /** It can't hold the entry being made (`collectionProblem`: the entry's options changed since it was chosen). */
  misfit: boolean;
}

/**
 * The collections row of the add dialog's entry steps (step 28.11, plan.md → Feature 20 "Add dialog: a wizard"): the
 * chosen collections as chips (× "Remove from Phase 1"), then the `collection-picker` "Add to a collection" for more,
 * at most 20. The host (`tmdb-check`, `entry-form`) draws the row's label and error and sends `value` as
 * `collectionIds`. The picker offers only the collections that can hold the entry being made (`entry`: the entry
 * options' part of the request; `utils/collection-flag`), so shared code never names the full mode. Inputs and
 * outputs only.
 */
@Component({
  selector: 'app-entry-collections',
  imports: [MatIconModule, CollectionPickerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './entry-collections.component.html',
  styleUrl: './entry-collections.component.scss',
})
export class EntryCollectionsComponent {
  /** Every collection the session sees. */
  readonly collections = input<Collection[]>([]);
  /** The entry being made, as far as what it fits depends on it (the entry options' request part). */
  readonly entry = input<unknown>(null);
  /** The chosen collection ids, in the order chosen (two-way). */
  readonly value = model<string[]>([]);

  protected readonly max = COLLECTIONS_MAX;
  protected readonly pickerText = signal('');
  private readonly picker = viewChild(CollectionPickerComponent);

  protected readonly offered = computed(() =>
    fittingCollections(this.collections(), { kind: 'entry', item: this.entry() }),
  );
  protected readonly chips = computed<Chip[]>(() => {
    const byId = new Map(this.collections().map((c) => [c.id, c]));
    return this.value().flatMap((id) => {
      const collection = byId.get(id);
      return collection ? [{ collection, misfit: collectionProblem(this.entry(), collection) !== null }] : [];
    });
  });
  protected readonly atLimit = computed(() => this.value().length >= COLLECTIONS_MAX);

  protected add(collection: Collection): void {
    if (this.value().includes(collection.id) || this.atLimit()) return;
    this.value.update((ids) => [...ids, collection.id]);
  }

  /** × on a chip: the collection is left out; the focus goes to the picker. */
  protected remove(id: string): void {
    this.value.update((ids) => ids.filter((i) => i !== id));
    this.picker()?.focus();
  }
}
