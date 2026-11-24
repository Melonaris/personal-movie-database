import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, model, output } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NgTemplateOutlet } from '@angular/common';
import { COMMA, ENTER } from '@angular/cdk/keycodes';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatChipInputEvent, MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { Subject, debounceTime, distinctUntilChanged } from 'rxjs';
import { FieldDef, Operator } from '../../models/field.model';
import { Suggestion } from '../../models/label.model';
import { QueryCondition } from '../../models/search.model';
import { ItemBadgeComponent } from '../item-badge/item-badge.component';
import { SuggestionPictureComponent } from '../suggestion-picture/suggestion-picture.component';
import { fieldLabel, isComplete, operatorLabel, valueShape, valuesFor } from '../../utils/search-query';
import { suggestionPictures } from '../../utils/suggestion-pictures';

/**
 * One condition of the query builder: field, operator and value inputs that match the field's value type (from
 * /api/fields). Inputs and outputs only: tag and genre suggestions come in through `suggestions`, the typed text goes
 * out through `labelSearch`. With `pictures` (the actor condition) every suggestion row has the picture on request
 * (review R55b, `components/suggestion-picture`).
 */
@Component({
  selector: 'app-query-condition',
  imports: [
    NgTemplateOutlet,
    MatAutocompleteModule,
    MatButtonModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    ItemBadgeComponent,
    SuggestionPictureComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './query-condition.component.html',
  styleUrl: './query-condition.component.scss',
})
export class QueryConditionComponent {
  readonly condition = model.required<QueryCondition>();
  /** The searchable fields of the session (from /api/fields). */
  readonly fields = input.required<FieldDef[]>();
  /** Suggestions for a tag, genre or actor value, for the last `labelSearch`. */
  readonly suggestions = input<Suggestion[]>([]);
  /** The suggestions are actors: each row gets the picture on request (review R55b). */
  readonly pictures = input(false);
  /** The backend's rejection of this condition in the last search, shown under the row. */
  readonly error = input<string | undefined>(undefined);
  readonly remove = output<void>();
  /** The typed text of a tag or genre value, debounced. */
  readonly labelSearch = output<string>();

  protected readonly separators = [ENTER, COMMA];
  protected readonly field = computed(() => this.fields().find((f) => f.key === this.condition().field));
  protected readonly shape = computed(() => valueShape(this.condition().cmp));
  protected readonly complete = computed(() =>
    isComplete(this.condition(), new Map(this.fields().map((f) => [f.key, f]))),
  );
  /** Tags, genres and actors, (step 15) the composer and (step 20) directors and creators: values with suggestions. */
  protected readonly isLabelField = computed(() => {
    const type = this.field()?.valueType;
    return type === 'MULTI' || type === 'REFERENCE' || type === 'REFERENCE_LIST';
  });
  protected readonly fieldLabel = fieldLabel;
  protected readonly operatorLabel = operatorLabel;

  private readonly typed = new Subject<string>();
  protected readonly openPictures = suggestionPictures();

  constructor() {
    this.typed
      .pipe(debounceTime(150), distinctUntilChanged(), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe((q) => this.labelSearch.emit(q));
  }

  /** A new field starts with its first operator and no values. */
  setField(key: string): void {
    const field = this.fields().find((f) => f.key === key);
    const cmp = field?.operators[0] ?? null;
    this.condition.update((c) => ({ ...c, field: field?.key ?? null, cmp, values: valuesFor(cmp, []) }));
  }

  setOperator(cmp: Operator): void {
    this.condition.update((c) => ({ ...c, cmp, values: valuesFor(cmp, c.values) }));
  }

  setValue(index: number, value: string): void {
    this.condition.update((c) => {
      const values = [...c.values];
      while (values.length <= index) values.push('');
      values[index] = value;
      return { ...c, values };
    });
  }

  /** IN: all values of a multiple select. */
  setValues(values: string[]): void {
    this.condition.update((c) => ({ ...c, values }));
  }

  addValue(raw: string): void {
    const value = raw.trim();
    if (value === '' || this.condition().values.includes(value)) return;
    this.condition.update((c) => ({ ...c, values: [...c.values, value] }));
  }

  removeValue(index: number): void {
    this.condition.update((c) => ({ ...c, values: c.values.filter((_, i) => i !== index) }));
  }

  protected onTokenEnd(event: MatChipInputEvent): void {
    this.addValue(event.value);
    event.chipInput.clear();
  }

  protected onType(event: Event): void {
    this.openPictures.close();
    if (this.isLabelField()) {
      this.typed.next((event.target as HTMLInputElement).value);
    }
  }

  protected inputValue(event: Event): string {
    return (event.target as HTMLInputElement | HTMLSelectElement).value;
  }

  protected selectedValues(event: Event): string[] {
    return [...(event.target as HTMLSelectElement).selectedOptions].map((o) => o.value);
  }

  protected htmlType(field: FieldDef): string {
    switch (field.valueType) {
      case 'DATE':
        return 'date';
      case 'NUMBER':
      case 'DURATION':
        return 'number';
      default:
        return 'text';
    }
  }
}
