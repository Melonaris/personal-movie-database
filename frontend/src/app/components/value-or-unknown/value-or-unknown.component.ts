import { ChangeDetectionStrategy, Component, computed, input, model } from '@angular/core';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { formatFieldValue, inputText, NEEDS_INPUT, parseInput, validateFieldValue } from '../../utils/field-format';
import { FieldDef, FieldValue } from '../../models/field.model';
import { MISSING, UNKNOWN } from '../../utils/field-values';

/**
 * The reusable "value or unknown" input: the field's normal typed input plus an "Unknown" checkbox.
 *
 * - typing a value gives {state:'KNOWN', value} (converted to the field's type)
 * - emptying the input gives {state:'MISSING'}
 * - ticking "Unknown" gives {state:'UNKNOWN'} and disables the input; unticking gives MISSING
 *
 * Use with two-way binding: `<app-value-or-unknown [field]="f" [(value)]="v" />`. Validation follows the rules from
 * /api/fields (min, max, allowed values, required); the parent can check them with `validateFieldValue`.
 */
@Component({
  selector: 'app-value-or-unknown',
  imports: [MatFormFieldModule, MatInputModule, MatCheckboxModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './value-or-unknown.component.html',
  styleUrl: './value-or-unknown.component.scss',
})
export class ValueOrUnknownComponent {
  readonly field = input.required<FieldDef>();
  readonly value = model<FieldValue>(MISSING);
  readonly disabled = input(false);

  protected readonly needsInputText = NEEDS_INPUT;
  protected readonly isUnknown = computed(() => this.value()?.state === 'UNKNOWN');
  protected readonly inputDisabled = computed(() => this.disabled() || this.isUnknown());
  protected readonly text = computed(() => inputText(this.field(), this.value()));
  protected readonly display = computed(() => formatFieldValue(this.field(), this.value()));
  protected readonly error = computed(() => validateFieldValue(this.field(), this.value()));
  protected readonly placeholder = computed(() => (this.isUnknown() ? this.field().unknownDisplay : ''));
  protected readonly needsInputHint = computed(
    () => this.value()?.state === 'MISSING' && this.field().needsInput && !this.field().required,
  );
  protected readonly htmlInputType = computed(() => {
    switch (this.field().widget) {
      case 'number':
      case 'duration':
        return 'number';
      case 'date':
        return 'date';
      default:
        return 'text';
    }
  });

  protected onInput(event: Event): void {
    const raw = (event.target as HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement).value;
    this.value.set(parseInput(this.field(), raw));
  }

  protected onUnknownChange(checked: boolean): void {
    this.value.set(checked ? UNKNOWN : MISSING);
  }
}
