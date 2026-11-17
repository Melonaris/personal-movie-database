import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { validateFieldValue } from '../fields/field-format';
import { EntryType, FieldDef, FieldValue, MISSING } from '../fields/field.model';
import { FieldService } from '../fields/field.service';
import { ValueOrUnknownComponent } from '../fields/value-or-unknown.component';
import { EntryWrite, FieldErrors, Label } from './entry.model';
import { LabelChipsComponent } from './label-chips.component';

/** Shown for a field the create form still needs. */
export const NEEDS_VALUE_OR_UNKNOWN = 'needs a value or must be marked unknown';

/**
 * The edit form, generated from /api/fields: one "value or unknown" input per editable field that applies to the type
 * (chips for tags and genres). A new field in the backend shows up here without a frontend change.
 *
 * - create: every applicable field that needs input must be filled or marked unknown before saving
 * - edit: only changed fields are sent; clearing a field is allowed (it becomes an open task)
 * - the hide toggle is rendered only when `hidden` is given (it is undefined in normal mode)
 */
@Component({
  selector: 'app-entry-form',
  imports: [ValueOrUnknownComponent, LabelChipsComponent, MatButtonModule, MatSlideToggleModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <form class="entry-form" (submit)="$event.preventDefault(); submit()">
      @for (f of formFields(); track f.key) {
        @if (f.widget === 'chips') {
          <app-label-chips
            [field]="f"
            [value]="valueOf(f.key)"
            (valueChange)="set(f.key, $event)"
            [labels]="f.key === 'genre' ? genreLabels() : tagLabels()"
          />
        } @else {
          <app-value-or-unknown [field]="f" [value]="valueOf(f.key)" (valueChange)="set(f.key, $event)" />
        }
        @if (errorFor(f.key); as message) {
          <div class="form-error" role="alert" [attr.data-error-for]="f.key">{{ message }}</div>
        }
      }
      @if (hidden() !== undefined) {
        <mat-slide-toggle class="hide-toggle" [checked]="hiddenValue()" (change)="hiddenValue.set($event.checked)"
          >Hidden</mat-slide-toggle
        >
      }
      @if (generalError(); as message) {
        <div class="form-error" role="alert">{{ message }}</div>
      }
      <div class="actions">
        <button mat-flat-button type="submit" [disabled]="busy()">{{ creating() ? 'Create' : 'Save' }}</button>
        <button mat-button type="button" (click)="cancelled.emit()">Cancel</button>
      </div>
    </form>
  `,
  styles: `
    .entry-form {
      max-width: 720px;
    }
    .form-error {
      color: var(--mat-sys-error);
      font: var(--mat-sys-body-small);
      margin: -4px 0 8px;
    }
    .hide-toggle {
      display: block;
      margin: 8px 0 16px;
    }
    .actions {
      display: flex;
      gap: 8px;
      margin-top: 8px;
    }
  `,
})
export class EntryFormComponent {
  private readonly fieldService = inject(FieldService);

  readonly type = input.required<EntryType>();
  readonly initial = input<Record<string, FieldValue>>({});
  readonly creating = input(false);
  /** The entry's hidden flag; undefined (normal mode) means no toggle at all. */
  readonly hidden = input<boolean | undefined>(undefined);
  readonly tagLabels = input<Label[]>([]);
  readonly genreLabels = input<Label[]>([]);
  readonly serverErrors = input<FieldErrors>({});
  readonly busy = input(false);

  readonly saved = output<EntryWrite>();
  readonly cancelled = output<void>();

  protected readonly values = signal<Record<string, FieldValue>>({});
  protected readonly hiddenValue = signal(false);
  protected readonly localErrors = signal<FieldErrors>({});

  /** Editable fields of the type, except `type` (fixed) and `hidden` (the toggle). */
  readonly formFields = computed<FieldDef[]>(() =>
    this.fieldService.editableFieldsFor(this.type()).filter((f) => f.key !== 'type' && f.key !== 'hidden'),
  );

  protected readonly generalError = computed(() => {
    const errors = this.serverErrors();
    const known = new Set(this.formFields().map((f) => f.key));
    const other = Object.entries(errors).filter(([k]) => !known.has(k));
    return other.length ? other.map(([k, v]) => `${k}: ${v}`).join('; ') : null;
  });

  constructor() {
    effect(() => {
      this.values.set({ ...this.initial() });
      this.localErrors.set({});
    });
    effect(() => this.hiddenValue.set(this.hidden() ?? false));
  }

  protected valueOf(key: string): FieldValue {
    return this.values()[key] ?? MISSING;
  }

  set(key: string, value: FieldValue): void {
    this.values.update((v) => ({ ...v, [key]: value }));
    this.localErrors.update((e) => {
      const { [key]: _removed, ...rest } = e;
      return rest;
    });
  }

  protected errorFor(key: string): string | null {
    return this.localErrors()[key] ?? this.serverErrors()[key] ?? null;
  }

  /** Validates and emits the write; returns whether it was valid. */
  submit(): boolean {
    const errors: FieldErrors = {};
    for (const f of this.formFields()) {
      const v = this.valueOf(f.key);
      const message = validateFieldValue(f, v);
      if (message) {
        errors[f.key] = message;
      } else if (this.creating() && f.needsInput && v.state === 'MISSING') {
        errors[f.key] = `${f.label} ${NEEDS_VALUE_OR_UNKNOWN}`;
      }
    }
    this.localErrors.set(errors);
    if (Object.keys(errors).length) {
      return false;
    }
    const fields: Record<string, FieldValue> = {};
    for (const f of this.formFields()) {
      const v = this.valueOf(f.key);
      if (this.creating() ? v.state !== 'MISSING' : !sameValue(v, this.initial()[f.key] ?? MISSING)) {
        fields[f.key] = v;
      }
    }
    if (this.creating()) {
      fields['type'] = { state: 'KNOWN', value: this.type() };
    }
    const write: EntryWrite = { fields };
    if (this.hidden() !== undefined && (this.creating() || this.hiddenValue() !== this.hidden())) {
      write.hidden = this.hiddenValue();
    }
    this.saved.emit(write);
    return true;
  }
}

function sameValue(a: FieldValue, b: FieldValue): boolean {
  return JSON.stringify(a) === JSON.stringify(b);
}
