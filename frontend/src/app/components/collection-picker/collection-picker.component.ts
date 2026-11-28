import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  model,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { Collection } from '../../models/collection.model';
import { hasCollectionNamed, pickerRows, PickerRow } from '../../utils/collection-graph';
import { NAME_MAX } from '../../utils/collection-form';
import { CollectionMarkComponent } from '../collection-mark/collection-mark.component';

/** A row of the dropdown: an existing collection, or `New collection "x"` for the typed text. */
export type CollectionPickerRow = ({ kind: 'collection' } & PickerRow) | { kind: 'new'; name: string };

let nextId = 0;

/**
 * The collection picker (docs/plan.md → Feature 20 "Shared pieces"), the `tag-adder` combobox pattern as an open
 * input: a dropdown (a listbox) of the collections whose name matches the text fuzzily (matched letters marked, by
 * name, at most 8), each with a muted "in Marvel, Favourites" to tell same-named ones apart and the full build's mark.
 * With `offerNew` and a text that names no collection, a last row `New collection "x"` asks for a new one
 * (`newRequested`). The first row is highlighted; the arrow keys move the highlight (wrapping), Enter or a click picks
 * it (`picked`) and empties the input, which keeps the focus for the next one. Escape closes the list; leaving the
 * input closes it too. `value` is the typed text (two-way).
 *
 * Inputs and outputs only: the opener passes the collections the picker may offer (`collections`, already filtered by
 * what fits: `utils/collection-flag`), the ids never offered (`exclude`) and the ones already chosen (`taken`).
 */
@Component({
  selector: 'app-collection-picker',
  imports: [MatIconModule, CollectionMarkComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection-picker.component.html',
  styleUrl: './collection-picker.component.scss',
})
export class CollectionPickerComponent {
  /** The collections the picker may offer. */
  readonly collections = input<Collection[]>([]);
  /** Ids never offered (the collection itself and its descendants, ...). */
  readonly exclude = input<readonly string[]>([]);
  /** Ids already chosen: never offered. */
  readonly taken = input<readonly string[]>([]);
  /** Offer `New collection "x"` when the text names no collection. */
  readonly offerNew = input(false);
  /** The input's accessible name and placeholder. */
  readonly label = input('Add to a collection');
  /** The typed text. */
  readonly value = model('');
  /** A collection was picked. */
  readonly picked = output<Collection>();
  /** The new-collection row was picked: the name (trimmed). */
  readonly newRequested = output<string>();

  private readonly inputEl = viewChild<ElementRef<HTMLInputElement>>('input');
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  protected readonly id = `collection-picker-${nextId++}`;
  protected readonly listId = `${this.id}-list`;
  /** The highlighted row. */
  protected readonly active = signal(0);
  /** The input has the focus and the list was not closed by Escape. */
  private readonly open = signal(false);

  protected readonly rows = computed<CollectionPickerRow[]>(() => {
    const rows: CollectionPickerRow[] = pickerRows(this.collections(), this.value(), {
      exclude: new Set(this.exclude()),
      taken: new Set(this.taken()),
    }).map((r) => ({ kind: 'collection' as const, ...r }));
    const text = this.value().trim();
    if (this.offerNew() && text !== '' && text.length <= NAME_MAX && !hasCollectionNamed(this.collections(), text)) {
      rows.push({ kind: 'new', name: text });
    }
    return rows;
  });
  protected readonly expanded = computed(() => this.open() && this.rows().length > 0);

  constructor() {
    // the highlight stays on a row (the list shrinks as the text or the chosen collections change)
    effect(() => {
      const n = this.rows().length;
      if (this.active() >= n) this.active.set(Math.max(0, n - 1));
    });
  }

  protected optionId(index: number): string {
    return `${this.id}-option-${index}`;
  }

  /** Puts the focus into the input (a dialog's first field). */
  focus(): void {
    this.inputEl()?.nativeElement.focus();
  }

  protected onType(event: Event): void {
    this.value.set((event.target as HTMLInputElement).value);
    this.active.set(0);
    this.open.set(true);
  }

  protected onKeydown(event: KeyboardEvent): void {
    const n = this.rows().length;
    switch (event.key) {
      case 'ArrowDown':
      case 'ArrowUp':
        event.preventDefault();
        this.open.set(true);
        if (n > 0) this.active.set((this.active() + (event.key === 'ArrowDown' ? 1 : n - 1)) % n);
        return;
      case 'Enter':
        // never submits the form around the picker
        event.preventDefault();
        if (this.expanded() && n > 0) this.pick(this.active());
        return;
      case 'Escape':
        if (this.expanded()) {
          event.preventDefault();
          event.stopPropagation();
          this.open.set(false);
        }
        return;
    }
  }

  /** Leaving the input (a click elsewhere, Tab) closes the list; a press on a row keeps the focus (see the template). */
  protected onBlur(event: FocusEvent): void {
    if (!this.host.nativeElement.contains(event.relatedTarget as Node | null)) this.open.set(false);
  }

  protected openList(): void {
    this.open.set(true);
  }

  /** Picks the row: emits it and empties the input, which keeps the focus. */
  pick(index: number): void {
    const row = this.rows()[index];
    if (!row) return;
    this.value.set('');
    this.active.set(0);
    const input = this.inputEl()?.nativeElement;
    if (input) {
      input.value = '';
      input.focus();
    }
    if (row.kind === 'collection') this.picked.emit(row.collection);
    else this.newRequested.emit(row.name);
  }
}
