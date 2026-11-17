import { ChangeDetectionStrategy, Component, computed, input, model } from '@angular/core';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { formatFieldValue, inputText, NEEDS_INPUT, parseInput, validateFieldValue } from './field-format';
import { FieldDef, FieldValue, MISSING, UNKNOWN } from './field.model';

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
  template: `
    @let f = field();
    <div class="value-or-unknown" [class.is-unknown]="isUnknown()" [attr.data-field]="f.key">
      @if (f.readOnly) {
        <div class="readonly">
          <span class="readonly-label">{{ f.label }}</span>
          <span class="readonly-value">{{ display() }}</span>
        </div>
      } @else {
        <mat-form-field appearance="outline" subscriptSizing="dynamic" class="value-input">
          <mat-label>{{ f.label }}</mat-label>
          @switch (f.widget) {
            @case ('textarea') {
              <textarea
                matInput
                rows="3"
                [value]="text()"
                [disabled]="inputDisabled()"
                [placeholder]="placeholder()"
                (input)="onInput($event)"
              ></textarea>
            }
            @case ('select') {
              <select matNativeControl [disabled]="inputDisabled()" (change)="onInput($event)">
                <option value="" [selected]="text() === ''">{{ placeholder() }}</option>
                @for (o of f.options; track o.value) {
                  <option [value]="o.value" [selected]="text() === o.value">{{ o.label }}</option>
                }
              </select>
            }
            @case ('boolean') {
              <select matNativeControl [disabled]="inputDisabled()" (change)="onInput($event)">
                <option value="" [selected]="text() === ''">{{ placeholder() }}</option>
                <option value="true" [selected]="text() === 'true'">Yes</option>
                <option value="false" [selected]="text() === 'false'">No</option>
              </select>
            }
            @default {
              <input
                matInput
                [type]="htmlInputType()"
                [attr.min]="f.min ?? null"
                [attr.max]="f.max ?? null"
                [value]="text()"
                [disabled]="inputDisabled()"
                [placeholder]="placeholder()"
                (input)="onInput($event)"
              />
              @if (f.widget === 'duration') {
                <span matTextSuffix>min</span>
              }
            }
          }
          @if (needsInputHint()) {
            <mat-hint class="needs-input">{{ needsInputText }}</mat-hint>
          }
        </mat-form-field>
        @if (f.supportsUnknown) {
          <mat-checkbox
            class="unknown-toggle"
            [checked]="isUnknown()"
            [disabled]="disabled()"
            (change)="onUnknownChange($event.checked)"
            >Unknown</mat-checkbox
          >
        }
        @if (error(); as message) {
          <div class="field-error" role="alert">{{ message }}</div>
        }
      }
    </div>
  `,
  styles: `
    .value-or-unknown {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0 12px;
      margin-bottom: 8px;
    }
    .value-input {
      flex: 1 1 240px;
    }
    .field-error {
      flex-basis: 100%;
      color: var(--mat-sys-error);
      font: var(--mat-sys-body-small);
    }
    .needs-input {
      color: var(--mat-sys-tertiary);
    }
    .readonly {
      display: flex;
      gap: 8px;
    }
    .readonly-label {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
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
