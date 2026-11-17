import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { ActivatedRoute, Router } from '@angular/router';
import { formatFieldValue } from '../fields/field-format';
import { FieldService } from '../fields/field.service';
import { EntryFormComponent } from '../entries/entry-form.component';
import { Entry, EntryWrite, FieldErrors, hasHiddenProperty, Label } from '../entries/entry.model';
import { EntryService } from '../entries/entry.service';
import { HiddenIconComponent } from '../entries/hidden-icon.component';

/**
 * One entry: all its fields (formatted per type, "needs input" for open tasks), tags and genres, an edit form generated
 * from /api/fields, and "move to trash". The hide toggle and the hidden icons only exist when the entry has the
 * `hidden` property, i.e. in full mode.
 */
@Component({
  selector: 'app-detail-page',
  imports: [MatButtonModule, MatChipsModule, MatSlideToggleModule, EntryFormComponent, HiddenIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (notFound()) {
      <h2>Not found</h2>
      <p>This entry doesn't exist.</p>
    } @else if (entry(); as e) {
      <h2>{{ e.title }} <app-hidden-icon [item]="e" /></h2>
      @if (editing()) {
        <app-entry-form
          [type]="e.type"
          [initial]="e.fields"
          [hidden]="hiddenFlag()"
          [tagLabels]="e.tags"
          [genreLabels]="e.genres"
          [serverErrors]="errors()"
          [busy]="busy()"
          (saved)="save($event)"
          (cancelled)="editing.set(false)"
        />
      } @else {
        <dl class="fields">
          @for (row of rows(); track row.key) {
            <dt>{{ row.label }}</dt>
            <dd [class.needs-input]="row.needsInput" [attr.data-field]="row.key">{{ row.text }}</dd>
          }
        </dl>
        <div class="labels">
          @for (group of labelGroups(); track group.title) {
            @if (group.labels.length) {
              <div class="label-group">
                <span class="label-title">{{ group.title }}</span>
                <mat-chip-set>
                  @for (l of group.labels; track l.id) {
                    <mat-chip [attr.data-label]="l.name">{{ l.name }} <app-hidden-icon [item]="l" /></mat-chip>
                  }
                </mat-chip-set>
              </div>
            }
          }
        </div>
        @if (hiddenFlag() !== undefined) {
          <mat-slide-toggle class="hide-toggle" [checked]="hiddenFlag()" (change)="setHidden($event.checked)"
            >Hidden</mat-slide-toggle
          >
        }
        <div class="actions">
          <button mat-flat-button type="button" (click)="editing.set(true)">Edit</button>
          <button mat-button type="button" class="delete" (click)="moveToTrash()">Move to trash</button>
        </div>
      }
    }
  `,
  styles: `
    .fields {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: 4px 16px;
    }
    dt {
      color: var(--mat-sys-on-surface-variant);
    }
    dd {
      margin: 0;
      white-space: pre-line;
    }
    .needs-input {
      color: var(--mat-sys-tertiary);
      font-style: italic;
    }
    .label-group {
      display: flex;
      align-items: center;
      gap: 8px;
      margin-top: 8px;
    }
    .hide-toggle {
      display: block;
      margin: 16px 0;
    }
    .actions {
      display: flex;
      gap: 8px;
      margin-top: 16px;
    }
  `,
})
export class DetailPage implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly entries = inject(EntryService);
  private readonly fieldService = inject(FieldService);

  readonly entry = signal<Entry | null>(null);
  readonly notFound = signal(false);
  readonly editing = signal(false);
  readonly busy = signal(false);
  readonly errors = signal<FieldErrors>({});

  /** The entry's hidden flag, or undefined when the response has no such property (normal mode). */
  readonly hiddenFlag = computed(() => {
    const e = this.entry();
    return e && hasHiddenProperty(e) ? e.hidden === true : undefined;
  });

  protected readonly rows = computed(() => {
    const e = this.entry();
    if (!e) {
      return [];
    }
    return this.fieldService
      .fieldsFor(e.type)
      .filter((f) => f.widget !== 'chips' && f.key !== 'hidden' && f.key !== 'title' && e.fields[f.key])
      .map((f) => {
        const value = e.fields[f.key];
        return {
          key: f.key,
          label: f.label,
          text: formatFieldValue(f, value) || '–',
          needsInput: value.state === 'MISSING' && f.needsInput,
        };
      });
  });

  protected readonly labelGroups = computed<{ title: string; labels: Label[] }[]>(() => {
    const e = this.entry();
    return e
      ? [
          { title: 'Genres', labels: e.genres },
          { title: 'Tags', labels: e.tags },
        ]
      : [];
  });

  ngOnInit(): void {
    this.fieldService.load().subscribe({ error: () => undefined });
    const id = this.route.snapshot.paramMap.get('id') ?? '';
    this.entries.get(id).subscribe({
      next: (e) => this.entry.set(e),
      error: () => this.notFound.set(true),
    });
  }

  save(write: EntryWrite): void {
    const e = this.entry();
    if (!e) {
      return;
    }
    this.busy.set(true);
    this.entries.update(e.id, write).subscribe({
      next: (updated) => {
        this.entry.set(updated);
        this.errors.set({});
        this.editing.set(false);
        this.busy.set(false);
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.errors.set(errorsOf(err));
      },
    });
  }

  setHidden(hidden: boolean): void {
    const e = this.entry();
    if (e) {
      this.entries.update(e.id, { fields: {}, hidden }).subscribe((updated) => this.entry.set(updated));
    }
  }

  moveToTrash(): void {
    const e = this.entry();
    if (e) {
      this.entries.delete(e.id).subscribe(() => void this.router.navigateByUrl('/'));
    }
  }
}

/** The field errors of a 400 response, or a general error. */
export function errorsOf(err: unknown): FieldErrors {
  if (err instanceof HttpErrorResponse && err.status === 400 && err.error?.errors) {
    return err.error.errors as FieldErrors;
  }
  return { request: 'Saving failed.' };
}
