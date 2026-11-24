import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  model,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatIconModule } from '@angular/material/icon';
import { Subject, debounceTime, distinctUntilChanged } from 'rxjs';
import { FieldDef, FieldValue } from '../../models/field.model';
import { Label } from '../../models/label.model';
import { MISSING, known } from '../../utils/field-values';
import { ItemBadgeComponent } from '../item-badge/item-badge.component';

let nextId = 0;

/**
 * Chips with suggestions for the tag and genre fields. The value is a list of names: {state:'KNOWN', value:[...]},
 * or MISSING when empty. Typing emits `search` (debounced); the page asks /api/tags or /api/genres, which in normal
 * mode only offer visible labels used by visible entries, and passes the result back as `suggestions` (the Check
 * step adds TMDB's genres not chosen yet).
 *
 * Since step 18.9 plain, in the tokens (no Material form field, chip grid or autocomplete): the chips, then the input
 * (a combobox with a listbox of suggestions while typing). Enter adds the typed name or the highlighted suggestion,
 * the arrow keys move through the suggestions, Backspace in the empty input removes the last chip; the list closes
 * on Escape (which then goes no further, so the dialog stays open), when the input loses the focus and on a press
 * anywhere else. `inline` (a row of the Check step) leaves the visible label to the row.
 *
 * Step 20: also the `reference-list` widget of the director and creator fields (closest reading: the same chips, whose
 * order matters there): with `reorderable` every chip has "Move earlier" / "Move later" buttons; the order of the
 * chips is the order of the list.
 */
@Component({
  selector: 'app-label-chips',
  imports: [MatIconModule, ItemBadgeComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './label-chips.component.html',
  styleUrl: './label-chips.component.scss',
})
export class LabelChipsComponent {
  readonly field = input.required<FieldDef>();
  readonly value = model<FieldValue>(MISSING);
  /** The entry's current labels, for their badges. */
  readonly labels = input<Label[]>([]);
  /** Suggestions for the last `search`. */
  readonly suggestions = input<Label[]>([]);
  /** A row of the Check step: no visible label (the row has it). */
  readonly inline = input(false);
  /** The order of the names matters (step 20, the `reference-list` widget): chips can be moved. */
  readonly reorderable = input(false);
  /** Shown in the input while no name is chosen (the Check step: TMDB's names while its switch is off). */
  readonly placeholder = input('');
  /** The typed text, debounced. */
  readonly search = output<string>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  protected readonly id = `chips-${nextId++}`;
  protected readonly query = signal('');
  /** Whether the suggestion list may show (typing opens it; Escape, blur and a press elsewhere close it). */
  protected readonly listOpen = signal(false);
  /** The highlighted suggestion (arrow keys), -1 for none. */
  protected readonly active = signal(-1);
  protected readonly names = computed(() => {
    const v = this.value();
    return v?.state === 'KNOWN' && Array.isArray(v.value) ? (v.value as string[]) : [];
  });
  /** Suggestions without the names already chosen (ignoring case). */
  protected readonly offered = computed(() => {
    const chosen = new Set(this.names().map((n) => n.toLowerCase()));
    return this.suggestions().filter((l) => !chosen.has(l.name.toLowerCase()));
  });
  readonly expanded = computed(() => this.listOpen() && this.query().trim() !== '' && this.offered().length > 0);

  private readonly typed = new Subject<string>();

  constructor() {
    this.typed
      .pipe(debounceTime(150), distinctUntilChanged(), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe((q) => this.search.emit(q));
    // A press anywhere outside closes the list (a press on a suggestion keeps the focus in the input).
    effect((onCleanup) => {
      if (!this.expanded()) {
        return;
      }
      const doc = this.host.nativeElement.ownerDocument;
      const onPress = (event: Event) => {
        if (!this.host.nativeElement.contains(event.target as Node)) {
          this.close();
        }
      };
      doc.addEventListener('pointerdown', onPress, true);
      onCleanup(() => doc.removeEventListener('pointerdown', onPress, true));
    });
  }

  protected labelFor(name: string): Label | undefined {
    return this.labels().find((l) => l.name === name);
  }

  protected optionId(index: number): string {
    return `${this.id}-option-${index}`;
  }

  protected onType(event: Event): void {
    const q = (event.target as HTMLInputElement).value;
    this.query.set(q);
    this.listOpen.set(true);
    this.active.set(-1);
    this.typed.next(q);
  }

  protected onKeydown(event: KeyboardEvent): void {
    const offered = this.offered();
    switch (event.key) {
      case 'Enter': {
        event.preventDefault();
        const picked = this.expanded() ? offered[this.active()] : undefined;
        this.add(picked ? picked.name : this.query());
        return;
      }
      case 'ArrowDown':
      case 'ArrowUp': {
        if (!offered.length || this.query().trim() === '') {
          return;
        }
        event.preventDefault();
        const n = offered.length;
        const from = this.expanded() ? this.active() : -1;
        const down = event.key === 'ArrowDown';
        this.listOpen.set(true);
        this.active.set(from < 0 ? (down ? 0 : n - 1) : (from + (down ? 1 : n - 1)) % n);
        return;
      }
      case 'Escape':
        if (this.expanded()) {
          event.preventDefault();
          event.stopPropagation();
          this.close();
        }
        return;
      case 'Backspace':
        if (this.query() === '' && this.names().length) {
          event.preventDefault();
          this.remove(this.names()[this.names().length - 1]);
        }
        return;
    }
  }

  protected close(): void {
    this.listOpen.set(false);
    this.active.set(-1);
  }

  /** Adds a name (trimmed, no duplicates ignoring case) and empties the input. */
  add(raw: string): void {
    const name = raw.trim();
    this.query.set('');
    this.close();
    if (name === '' || this.names().some((n) => n.toLowerCase() === name.toLowerCase())) {
      return;
    }
    this.value.set(known([...this.names(), name]));
  }

  /** Moves a name one place earlier (`-1`) or later (`1`); nothing at either end. */
  move(name: string, by: -1 | 1): void {
    const names = [...this.names()];
    const from = names.indexOf(name);
    const to = from + by;
    if (from < 0 || to < 0 || to >= names.length) {
      return;
    }
    [names[from], names[to]] = [names[to], names[from]];
    this.value.set(known(names));
  }

  remove(name: string): void {
    const rest = this.names().filter((n) => n !== name);
    this.value.set(rest.length ? known(rest) : MISSING);
  }
}
