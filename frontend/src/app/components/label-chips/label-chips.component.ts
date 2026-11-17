import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, model, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatAutocompleteModule, MatAutocompleteSelectedEvent } from '@angular/material/autocomplete';
import { MatChipInputEvent, MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { Subject, debounceTime, distinctUntilChanged } from 'rxjs';
import { FieldDef, FieldValue } from '../../models/field.model';
import { Label } from '../../models/label.model';
import { MISSING, known } from '../../utils/field-values';
import { HiddenIconComponent } from '../hidden-icon/hidden-icon.component';

/**
 * Chips with autocomplete for the tag and genre fields. The value is a list of names: {state:'KNOWN', value:[...]},
 * or MISSING when empty. Typing emits `search` (debounced); the page asks /api/tags or /api/genres, which in normal
 * mode only offer visible labels used by visible entries, and passes the result back as `suggestions`.
 */
@Component({
  selector: 'app-label-chips',
  imports: [MatChipsModule, MatFormFieldModule, MatAutocompleteModule, MatIconModule, HiddenIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './label-chips.component.html',
  styleUrl: './label-chips.component.scss',
})
export class LabelChipsComponent {
  readonly field = input.required<FieldDef>();
  readonly value = model<FieldValue>(MISSING);
  /** The entry's current labels, to mark hidden ones in full mode. */
  readonly labels = input<Label[]>([]);
  /** Suggestions for the last `search`. */
  readonly suggestions = input<Label[]>([]);
  /** The typed text, debounced. */
  readonly search = output<string>();

  protected readonly query = signal('');
  protected readonly names = computed(() => {
    const v = this.value();
    return v?.state === 'KNOWN' && Array.isArray(v.value) ? (v.value as string[]) : [];
  });
  /** Suggestions without the names already chosen. */
  protected readonly offered = computed(() => this.suggestions().filter((l) => !this.names().includes(l.name)));

  private readonly typed = new Subject<string>();

  constructor() {
    this.typed
      .pipe(debounceTime(150), distinctUntilChanged(), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe((q) => this.search.emit(q));
  }

  protected labelFor(name: string): Label | undefined {
    return this.labels().find((l) => l.name === name);
  }

  protected onType(event: Event): void {
    const q = (event.target as HTMLInputElement).value;
    this.query.set(q);
    this.typed.next(q);
  }

  protected addFromInput(event: MatChipInputEvent): void {
    this.add(event.value);
    event.chipInput.clear();
  }

  protected select(event: MatAutocompleteSelectedEvent): void {
    this.add(String(event.option.value));
  }

  /** Adds a name (trimmed, no duplicates). */
  add(raw: string): void {
    const name = raw.trim();
    this.query.set('');
    if (name === '' || this.names().includes(name)) {
      return;
    }
    this.value.set(known([...this.names(), name]));
  }

  remove(name: string): void {
    const rest = this.names().filter((n) => n !== name);
    this.value.set(rest.length ? known(rest) : MISSING);
  }
}
