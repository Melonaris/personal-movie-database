import { ChangeDetectionStrategy, Component, computed, effect, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { EntryRequest, FieldErrors } from '../../models/entry.model';
import { EntryType, FieldDef, FieldValue } from '../../models/field.model';
import { Label, LabelKind } from '../../models/label.model';
import { readableErrors } from '../../utils/api-error';
import { validateFieldValue } from '../../utils/field-format';
import { MISSING, appliesTo, toEntryRequest } from '../../utils/field-values';
import { LabelChipsComponent } from '../label-chips/label-chips.component';
import { ValueOrUnknownComponent } from '../value-or-unknown/value-or-unknown.component';

/** Shown for a field the create form still needs. */
export const NEEDS_VALUE_OR_UNKNOWN = 'needs a value or must be marked unknown';

/** A request for tag or genre suggestions; the page answers it through `tagSuggestions` / `genreSuggestions`. */
export interface LabelSearch {
  kind: LabelKind;
  query: string;
}

/**
 * The edit form, generated from the field list (/api/fields, passed in by the page): one "value or unknown" input per
 * editable field that applies to the type (chips for tags and genres). A new field in the backend shows up here
 * without a frontend change.
 *
 * - create: every applicable field that needs input must be filled or marked unknown before saving
 * - edit: only changed fields are sent; clearing a field is allowed (it becomes an open task)
 * - the hide toggle is rendered only when `hidden` is given (it is undefined in normal mode)
 *
 * Inputs and outputs only: the page loads the fields and answers label searches.
 */
@Component({
  selector: 'app-entry-form',
  imports: [ValueOrUnknownComponent, LabelChipsComponent, MatButtonModule, MatSlideToggleModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './entry-form.component.html',
  styleUrl: './entry-form.component.scss',
})
export class EntryFormComponent {
  /** All fields from /api/fields. */
  readonly fields = input<FieldDef[]>([]);
  readonly type = input.required<EntryType>();
  readonly initial = input<Record<string, FieldValue>>({});
  readonly creating = input(false);
  /** The entry's hidden flag; undefined (normal mode) means no toggle at all. */
  readonly hidden = input<boolean | undefined>(undefined);
  readonly tagLabels = input<Label[]>([]);
  readonly genreLabels = input<Label[]>([]);
  readonly tagSuggestions = input<Label[]>([]);
  readonly genreSuggestions = input<Label[]>([]);
  readonly serverErrors = input<FieldErrors>({});
  readonly busy = input(false);
  /** Only these field keys (e.g. a task's missing fields in the quick-fill); null = every editable field. */
  readonly only = input<string[] | null>(null);
  readonly cancelLabel = input('Cancel');

  readonly saved = output<EntryRequest>();
  readonly cancelled = output<void>();
  readonly labelSearch = output<LabelSearch>();

  protected readonly values = signal<Record<string, FieldValue>>({});
  protected readonly hiddenValue = signal(false);
  protected readonly localErrors = signal<FieldErrors>({});

  /** Editable fields of the type, except `type` (fixed) and `hidden` (the toggle); only `only` if given. */
  readonly formFields = computed<FieldDef[]>(() => {
    const only = this.only();
    return this.fields().filter(
      (f) =>
        appliesTo(f, this.type()) &&
        !f.readOnly &&
        f.key !== 'type' &&
        f.key !== 'hidden' &&
        (only === null || only.includes(f.key)),
    );
  });

  protected readonly generalError = computed(() => {
    const errors = this.serverErrors();
    const known = new Set(this.formFields().map((f) => f.key));
    const other = Object.entries(errors).filter(([k]) => !known.has(k));
    return other.length ? readableErrors(Object.fromEntries(other)).join(' ') : null;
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

  /** Validates and emits the request; returns whether it was valid. */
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
    const changed: Record<string, FieldValue> = {};
    for (const f of this.formFields()) {
      const v = this.valueOf(f.key);
      if (this.creating() ? v.state !== 'MISSING' : !sameValue(v, this.initial()[f.key] ?? MISSING)) {
        changed[f.key] = v;
      }
    }
    const request = toEntryRequest(changed);
    if (this.creating()) {
      request.type = this.type();
    }
    if (this.hidden() !== undefined && (this.creating() || this.hiddenValue() !== this.hidden())) {
      request.hidden = this.hiddenValue();
    }
    this.saved.emit(request);
    return true;
  }
}

function sameValue(a: FieldValue, b: FieldValue): boolean {
  return JSON.stringify(a) === JSON.stringify(b);
}
