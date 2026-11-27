import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { Label } from '../../models/label.model';
import { fuzzyFilter, highlightParts, TextPart } from '../../utils/fuzzy-match';
import { ItemBadgeComponent } from '../item-badge/item-badge.component';

/** At most this many existing tags are offered (plan.md → Feature 18 "Tags"). */
export const TAG_ADDER_LIMIT = 5;

/** A row of the dropdown: an existing tag with its highlighted name, or "Add new tag" for the typed text. */
export type TagAdderRow =
  | { kind: 'tag'; label: Label; parts: TextPart[] }
  | { kind: 'new'; name: string };

let nextId = 0;

/**
 * The entry page's tag adder (step 26, plan.md → Feature 18 "Tags"): a dashed "+ Tag" pill that opens an inline input
 * (a combobox) with a dropdown (a listbox) of existing tags matching the text fuzzily (`utils/fuzzy-match`, matched
 * letters marked, the entry's own tags left out, at most {@link TAG_ADDER_LIMIT}), and, when the text names no tag
 * yet, a last row `Add new tag "<text>"`. The first row is highlighted; the arrow keys move the highlight (wrapping),
 * Enter or a click adds the highlighted row's name (`added`) and empties the input, which stays open for the next one.
 * Escape closes it (the focus goes back to the pill); so does leaving it (a click elsewhere).
 *
 * Inputs and outputs only: the page passes the existing tags it got from the session-filtered `/api/tags` (`tags`,
 * loaded when the adder opens: `opened`) and the entry's tags (`taken`), and saves what `added` names. Names compare
 * ignoring case, as the backend links them.
 */
@Component({
  selector: 'app-tag-adder',
  imports: [MatIconModule, ItemBadgeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './tag-adder.component.html',
  styleUrl: './tag-adder.component.scss',
})
export class TagAdderComponent {
  /** The existing tags the session may see (the suggestions). */
  readonly tags = input<Label[]>([]);
  /** The entry's tags: never offered, and a name among them is no new tag. */
  readonly taken = input<Label[]>([]);
  /** The adder opened (the page loads the existing tags). */
  readonly opened = output<void>();
  /** A tag to add to the entry: an existing tag's name or a new one (trimmed). */
  readonly added = output<string>();

  private readonly injector = inject(Injector);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly inputEl = viewChild<ElementRef<HTMLInputElement>>('input');
  private readonly pillEl = viewChild<ElementRef<HTMLButtonElement>>('pill');

  protected readonly id = `tag-adder-${nextId++}`;
  protected readonly listId = `${this.id}-list`;
  readonly open = signal(false);
  protected readonly query = signal('');
  /** The highlighted row. */
  protected readonly active = signal(0);

  readonly rows = computed<TagAdderRow[]>(() => {
    const taken = new Set(this.taken().map((l) => l.name.toLowerCase()));
    const free = this.tags().filter((l) => !taken.has(l.name.toLowerCase()));
    const rows: TagAdderRow[] = fuzzyFilter(this.query(), free, (l) => l.name, TAG_ADDER_LIMIT).map((r) => ({
      kind: 'tag',
      label: r.item,
      parts: highlightParts(r.item.name, r.match.indices),
    }));
    const text = this.query().trim();
    const known = (l: Label) => l.name.toLowerCase() === text.toLowerCase();
    if (text !== '' && !this.tags().some(known) && !this.taken().some(known)) {
      rows.push({ kind: 'new', name: text });
    }
    return rows;
  });
  protected readonly expanded = computed(() => this.open() && this.rows().length > 0);

  constructor() {
    // the highlight stays on a row (the list shrinks when a tag is added or the suggestions arrive)
    effect(() => {
      const n = this.rows().length;
      if (this.active() >= n) this.active.set(Math.max(0, n - 1));
    });
  }

  protected optionId(index: number): string {
    return `${this.id}-option-${index}`;
  }

  /** The pill was clicked: the input replaces it and takes the focus. */
  start(): void {
    this.query.set('');
    this.active.set(0);
    this.open.set(true);
    this.opened.emit();
    afterNextRender(() => this.inputEl()?.nativeElement.focus(), { injector: this.injector });
  }

  /** Closes the input; with `focusPill` (Escape) the focus goes back to the pill. */
  close(focusPill = false): void {
    if (!this.open()) return;
    this.open.set(false);
    this.query.set('');
    if (focusPill) afterNextRender(() => this.pillEl()?.nativeElement.focus(), { injector: this.injector });
  }

  protected onType(event: Event): void {
    this.query.set((event.target as HTMLInputElement).value);
    this.active.set(0);
  }

  protected onKeydown(event: KeyboardEvent): void {
    const n = this.rows().length;
    switch (event.key) {
      case 'ArrowDown':
      case 'ArrowUp':
        event.preventDefault();
        if (n > 0) this.active.set((this.active() + (event.key === 'ArrowDown' ? 1 : n - 1)) % n);
        return;
      case 'Enter':
        event.preventDefault();
        if (n > 0) this.pick(this.active());
        return;
      case 'Escape':
        event.preventDefault();
        event.stopPropagation();
        this.close(true);
        return;
    }
  }

  /** Leaving the input (a click elsewhere, Tab) closes it; a press on a row keeps the focus (see the template). */
  protected onBlur(event: FocusEvent): void {
    if (!this.host.nativeElement.contains(event.relatedTarget as Node | null)) this.close();
  }

  /** Adds the row's name and empties the input; it stays open for the next tag. */
  pick(index: number): void {
    const row = this.rows()[index];
    if (!row) return;
    this.added.emit(row.kind === 'tag' ? row.label.name : row.name);
    this.query.set('');
    this.active.set(0);
    const input = this.inputEl()?.nativeElement;
    if (input) {
      input.value = '';
      input.focus();
    }
  }
}
