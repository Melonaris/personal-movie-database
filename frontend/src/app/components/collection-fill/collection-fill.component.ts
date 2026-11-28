import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { Collection } from '../../models/collection.model';
import { Entry } from '../../models/entry.model';
import { typeYearText } from '../../utils/field-format';
import { CollectionPickerComponent } from '../collection-picker/collection-picker.component';

/** How long the library search waits after the last key (the library's 300 ms). */
export const FILL_SEARCH_DELAY_MS = 300;

/** The library search's longest text (the library's title limit). */
const MAX_SEARCH = 200;

/** A member chosen for (or added to) the collection in this dialog: an entry or a collection, newest first. */
export interface FillItem {
  kind: 'entry' | 'collection';
  id: string;
  /** The entry's title or the collection's name. */
  name: string;
  /** "Movie · 2001", or "8 members". */
  detail: string;
  /** A new entry made in this dialog (left out, it stays in the library). */
  made?: boolean;
  /** Decision U7: the series was created, but its watchthrough could not be started. */
  note?: string;
  /** Step 28.16: a new entry or sub-collection, created only by Done / Create collection (`id` is the dialog's key). */
  isNew?: boolean;
  /** Done already created it (listed only for its note). */
  done?: boolean;
  /** Done / Create collection could not create or add it: why (it stays listed). */
  error?: string;
}

/** "Movie · 2001": an entry's type and year. */
export function entryDetail(entry: Pick<Entry, 'type' | 'releaseDate'>): string {
  return typeYearText(entry.type, entry.releaseDate?.slice(0, 4));
}

let nextId = 0;

/**
 * The add wizard's Fill step (docs/plan.md → Feature 20 "Add dialog: a wizard", step 28.10), for a new collection
 * ("Fill Phase 1": members are only chosen, Create collection makes it; disabled with its reason until one is chosen)
 * or an existing one ("Add to Phase 1": every add is saved at once by the opener, Done closes). **Add a new entry**
 * (`newEntry`), **Add from your library** (a title search, debounced 300 ms; at most 10 rows with checkboxes; rows
 * already in show `alreadyText` and no checkbox; "Choose 3" / "Add 3": `entriesChosen`), **Add collections** (the
 * collection picker: `collectionPicked`), and the list of what was chosen or added, newest first, each with ×
 * (`leftOut`). Inputs and outputs only: the opener searches (`searched` → `results`, already limited to the entries
 * the collection can hold) and makes the calls.
 */
@Component({
  selector: 'app-collection-fill',
  imports: [MatButtonModule, MatIconModule, CollectionPickerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-fill.component.html',
  styleUrl: './collection-fill.component.scss',
})
export class CollectionFillComponent {
  /** The collection's name. */
  readonly name = input.required<string>();
  /** An existing collection: every add is saved at once. */
  readonly existing = input(false);
  /**
   * Only the entry part (Add a new entry, Add from your library) or only the collection part (Add collections), as
   * the collection page's Add entry and Add sub-collection ask (step 28.16); null = both.
   */
  readonly part = input<'entries' | 'collections' | null>(null);
  /** The library search's rows (at most 10); null = nothing searched. */
  readonly results = input<readonly Entry[] | null>(null);
  readonly searching = input(false);
  /** Entries already in (or chosen): no checkbox. */
  readonly alreadyIn = input<readonly string[]>([]);
  /** The collections Add collections may offer (already limited to those that fit). */
  readonly collections = input<Collection[]>([]);
  /** Collections never offered (itself, its would-be parents' ancestors). */
  readonly exclude = input<readonly string[]>([]);
  /** Collections already in or chosen. */
  readonly taken = input<readonly string[]>([]);
  /** What was chosen (new) or added (existing) in this dialog, newest first. */
  readonly chosen = input<readonly FillItem[]>([]);
  readonly busy = input(false);
  /** A refused add or create, as one line. */
  readonly error = input<string | null>(null);

  readonly searched = output<string>();
  readonly entriesChosen = output<Entry[]>();
  readonly collectionPicked = output<Collection>();
  readonly newEntry = output<void>();
  readonly leftOut = output<FillItem>();
  /** New collection: Create collection. */
  readonly created = output<void>();
  /** Existing collection: Done. */
  readonly done = output<void>();
  /** Offer New sub-collection in the collection part (Add sub-collection, step 28.16). */
  readonly canCreateCollection = input(false);
  /** New sub-collection: a new collection inside this one, kept until Done. */
  readonly newCollection = output<void>();
  /** New collection: Back to its form. */
  readonly back = output<void>();

  protected readonly id = `collection-fill-${nextId++}`;
  protected readonly maxSearch = MAX_SEARCH;
  protected readonly text = signal('');
  protected readonly pickerText = signal('');
  private readonly checked = signal<ReadonlySet<string>>(new Set());
  private timer: ReturnType<typeof setTimeout> | undefined;

  protected readonly alreadyText = computed(() => (this.existing() ? `Already in ${this.name()}` : 'Chosen'));
  /** The ticked rows that are still shown and not already in. */
  private readonly ticked = computed(() => {
    const inIds = new Set(this.alreadyIn());
    return (this.results() ?? []).filter((e) => this.checked().has(e.id) && !inIds.has(e.id));
  });
  protected readonly chooseLabel = computed(() => {
    const n = this.ticked().length;
    const verb = this.existing() ? 'Add' : 'Choose';
    return n > 0 ? `${verb} ${n}` : verb;
  });
  protected readonly canChoose = computed(() => this.ticked().length > 0 && !this.busy());
  protected readonly listHeading = computed(() => (this.existing() ? 'To add' : 'Chosen so far'));
  protected readonly canCreate = computed(() => this.chosen().length > 0 && !this.busy());

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
  }

  protected isIn(entry: Entry): boolean {
    return this.alreadyIn().includes(entry.id);
  }

  protected isChecked(entry: Entry): boolean {
    return this.checked().has(entry.id);
  }

  protected detailOf(entry: Entry): string {
    return entryDetail(entry);
  }

  protected removeLabel(item: FillItem): string {
    return `Leave out ${item.name}`;
  }

  protected onSearch(event: Event): void {
    this.text.set((event.target as HTMLInputElement).value);
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.searched.emit(this.text().trim()), FILL_SEARCH_DELAY_MS);
  }

  /** Enter searches at once. */
  protected searchNow(): void {
    clearTimeout(this.timer);
    this.searched.emit(this.text().trim());
  }

  protected toggle(entry: Entry, event: Event): void {
    const on = (event.target as HTMLInputElement).checked;
    this.checked.update((ids) => {
      const next = new Set(ids);
      if (on) next.add(entry.id);
      else next.delete(entry.id);
      return next;
    });
  }

  protected choose(): void {
    const ticked = this.ticked();
    if (ticked.length === 0 || this.busy()) return;
    this.checked.set(new Set());
    this.entriesChosen.emit([...ticked]);
  }
}
