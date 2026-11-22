import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, model, output } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatAutocompleteModule, MatAutocompleteSelectedEvent } from '@angular/material/autocomplete';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Subject, debounceTime, distinctUntilChanged } from 'rxjs';
import { FieldDef, FieldValue } from '../../models/field.model';
import { Label } from '../../models/label.model';
import { MISSING, known } from '../../utils/field-values';

/**
 * The input of a REFERENCE field (step 15: the composer): one name, with suggestions. The value is {state:'KNOWN',
 * value: name}, or MISSING when empty (clearing the input clears the field). Typing emits `search` (debounced); the
 * page asks /api/composers, which in normal mode only offers composers of entries it may see, and passes the result
 * back as `suggestions`. A name no suggestion has creates a new composer on save. Never "unknown".
 */
@Component({
  selector: 'app-reference-input',
  imports: [MatFormFieldModule, MatInputModule, MatAutocompleteModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './reference-input.component.html',
  styleUrl: './reference-input.component.scss',
})
export class ReferenceInputComponent {
  readonly field = input.required<FieldDef>();
  readonly value = model<FieldValue>(MISSING);
  /** Suggestions for the last `search`. */
  readonly suggestions = input<Label[]>([]);
  /** The typed text, debounced. */
  readonly search = output<string>();

  protected readonly text = computed(() => {
    const v = this.value();
    return v?.state === 'KNOWN' && typeof v.value === 'string' ? v.value : '';
  });

  private readonly typed = new Subject<string>();

  constructor() {
    this.typed
      .pipe(debounceTime(150), distinctUntilChanged(), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe((q) => this.search.emit(q));
  }

  protected onType(event: Event): void {
    const raw = (event.target as HTMLInputElement).value;
    this.set(raw);
    this.typed.next(raw.trim());
  }

  protected select(event: MatAutocompleteSelectedEvent): void {
    this.set(String(event.option.value));
  }

  /** Empty (after trimming) is MISSING; anything else the name as typed (the backend trims it). */
  set(raw: string): void {
    this.value.set(raw.trim() === '' ? MISSING : known(raw));
  }
}
