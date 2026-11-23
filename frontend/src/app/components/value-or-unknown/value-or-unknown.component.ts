import { ChangeDetectionStrategy, Component, ElementRef, computed, input, model, viewChild } from '@angular/core';
import { FieldDef, FieldValue } from '../../models/field.model';
import { fullDate } from '../../utils/dates';
import { formatFieldValue, inputText, NEEDS_INPUT, parseInput, validateFieldValue } from '../../utils/field-format';
import { MISSING, UNKNOWN } from '../../utils/field-values';

/** What an input shows while its value is Unknown (plan.md → Feature 9 "Add dialog"). */
export const UNKNOWN_TEXT = 'Unknown';

let nextId = 0;

/**
 * The reusable "value or unknown" input: the field's typed input plus an "Unknown" tick. Since step 18.9 a plain
 * 30 px input in the tokens (`pmdb-input`, styles.scss) instead of a Material form field, so the Check step's rows and
 * the entry form share one row style.
 *
 * - typing a value gives {state:'KNOWN', value} (converted to the field's type)
 * - emptying the input gives {state:'MISSING'} (with `emptyIsUnknown`, decision U8: {state:'UNKNOWN'})
 * - ticking "Unknown" gives {state:'UNKNOWN'}, clears and disables the input, which shows "Unknown"; unticking gives
 *   MISSING (with `emptyIsUnknown` the input stays usable: typing a number unticks it, clearing it ticks it again)
 *
 * The Check step's rows (`inline`) have their label in the row, so the input is named by `aria-label`; the Unknown
 * tick then always has its reserved slot at the right end (empty for a field that can't be unknown). `taken` shows a
 * value that is not one's own (TMDB's): the same input element, flat and read-only (a release date in full), the
 * Unknown slot kept but invisible, so switching it never moves anything. `placeholder` shows in the empty input.
 *
 * Use with two-way binding: `<app-value-or-unknown [field]="f" [(value)]="v" />`. Validation follows the rules from
 * /api/fields (min, max, allowed values, required); the parent can check them with `validateFieldValue`.
 */
@Component({
  selector: 'app-value-or-unknown',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './value-or-unknown.component.html',
  styleUrl: './value-or-unknown.component.scss',
})
export class ValueOrUnknownComponent {
  readonly field = input.required<FieldDef>();
  readonly value = model<FieldValue>(MISSING);
  readonly disabled = input(false);
  /** A row of the Check step: no visible label (the row has it), the Unknown slot always reserved. */
  readonly inline = input(false);
  /** The value is taken from elsewhere (TMDB): flat, read-only, the Unknown tick invisible in its slot. */
  readonly taken = input(false);
  /** Shown in the empty input (the Check step: TMDB's value while its switch is off). */
  readonly placeholder = input('');
  /** Decision U8: an empty input is Unknown, and the input stays usable while Unknown. */
  readonly emptyIsUnknown = input(false);

  protected readonly id = `value-${nextId++}`;
  protected readonly needsInputText = NEEDS_INPUT;
  protected readonly unknownText = UNKNOWN_TEXT;
  private readonly control = viewChild<ElementRef<HTMLElement>>('control');

  protected readonly isSelect = computed(() => ['select', 'boolean'].includes(this.field().widget));
  protected readonly isUnknown = computed(() => this.value()?.state === 'UNKNOWN');
  protected readonly inputDisabled = computed(
    () => this.disabled() || (this.isUnknown() && !this.emptyIsUnknown()) || (this.taken() && this.isSelect()),
  );
  protected readonly text = computed(() => {
    const f = this.field();
    const v = this.value();
    if (this.taken() && v?.state === 'KNOWN' && !this.isSelect()) {
      return f.valueType === 'DATE' ? fullDate(String(v.value)) : formatFieldValue(f, v);
    }
    return inputText(f, v);
  });
  protected readonly display = computed(() => formatFieldValue(this.field(), this.value()));
  protected readonly error = computed(() => (this.taken() ? null : validateFieldValue(this.field(), this.value())));
  protected readonly shownPlaceholder = computed(() =>
    this.isUnknown() ? UNKNOWN_TEXT : this.taken() ? '' : this.placeholder(),
  );
  protected readonly needsInputHint = computed(
    () => !this.inline() && this.value()?.state === 'MISSING' && this.field().needsInput && !this.field().required,
  );
  protected readonly htmlInputType = computed(() => {
    if (this.taken()) {
      return 'text';
    }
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
    const parsed = parseInput(this.field(), raw);
    this.value.set(parsed.state === 'MISSING' && this.emptyIsUnknown() ? UNKNOWN : parsed);
  }

  protected onUnknownChange(checked: boolean): void {
    this.value.set(checked ? UNKNOWN : MISSING);
    if (!checked && this.emptyIsUnknown()) {
      this.control()?.nativeElement.focus();
    }
  }
}
