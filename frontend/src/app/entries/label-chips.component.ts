import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, model, signal } from '@angular/core';
import { MatAutocompleteModule, MatAutocompleteSelectedEvent } from '@angular/material/autocomplete';
import { MatChipInputEvent, MatChipsModule } from '@angular/material/chips';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { Subject, debounceTime, distinctUntilChanged, switchMap } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FieldDef, FieldValue, MISSING, known } from '../fields/field.model';
import { HiddenIconComponent } from './hidden-icon.component';
import { Label } from './entry.model';
import { EntryService } from './entry.service';

/**
 * Chips with autocomplete for the tag and genre fields. The value is a list of names: {state:'KNOWN', value:[...]},
 * or MISSING when empty. Suggestions come from /api/tags or /api/genres, which in normal mode only offer visible
 * labels used by visible entries.
 */
@Component({
  selector: 'app-label-chips',
  imports: [MatChipsModule, MatFormFieldModule, MatAutocompleteModule, MatIconModule, HiddenIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <mat-form-field appearance="outline" subscriptSizing="dynamic" class="chips" [attr.data-field]="field().key">
      <mat-label>{{ field().label }}</mat-label>
      <mat-chip-grid #grid [attr.aria-label]="field().label">
        @for (name of names(); track name) {
          <mat-chip-row (removed)="remove(name)" [attr.data-name]="name">
            {{ name }}
            <app-hidden-icon [item]="labelFor(name)" />
            <button matChipRemove [attr.aria-label]="'Remove ' + name">
              <mat-icon fontSet="material-symbols-outlined">cancel</mat-icon>
            </button>
          </mat-chip-row>
        }
        <input
          [matChipInputFor]="grid"
          [matAutocomplete]="auto"
          [value]="query()"
          (input)="onType($event)"
          (matChipInputTokenEnd)="addFromInput($event)"
        />
      </mat-chip-grid>
      <mat-autocomplete #auto="matAutocomplete" (optionSelected)="select($event)">
        @for (s of suggestions(); track s.id) {
          <mat-option [value]="s.name">{{ s.name }} <app-hidden-icon [item]="s" /></mat-option>
        }
      </mat-autocomplete>
    </mat-form-field>
  `,
  styles: `
    .chips {
      width: 100%;
      margin-bottom: 8px;
    }
  `,
})
export class LabelChipsComponent {
  private readonly entries = inject(EntryService);

  readonly field = input.required<FieldDef>();
  readonly value = model<FieldValue>(MISSING);
  /** The entry's current labels, to mark hidden ones in full mode. */
  readonly labels = input<Label[]>([]);

  protected readonly query = signal('');
  protected readonly suggestions = signal<Label[]>([]);
  protected readonly names = computed(() => {
    const v = this.value();
    return v?.state === 'KNOWN' && Array.isArray(v.value) ? (v.value as string[]) : [];
  });

  private readonly typed = new Subject<string>();

  constructor() {
    this.typed
      .pipe(
        debounceTime(150),
        distinctUntilChanged(),
        switchMap((q) => this.entries.labels(this.kind(), q)),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe((list) => this.suggestions.set(list.filter((l) => !this.names().includes(l.name))));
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

  private kind(): 'tag' | 'genre' {
    return this.field().key === 'genre' ? 'genre' : 'tag';
  }
}
