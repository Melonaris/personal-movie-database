import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { EntryFormComponent, LabelSearch } from '../../components/entry-form/entry-form.component';
import { HiddenIconComponent } from '../../components/hidden-icon/hidden-icon.component';
import { Entry, EntryRequest, FieldErrors } from '../../models/entry.model';
import { Label } from '../../models/label.model';
import { EntryService } from '../../services/entry.service';
import { FieldService } from '../../services/field.service';
import { LabelService } from '../../services/label.service';
import { formatFieldValue } from '../../utils/field-format';
import { errorsOf, fieldValueOf, fieldValuesOf, hasHiddenProperty } from '../../utils/field-values';

/**
 * One entry: all its fields (formatted per type, "needs input" for open tasks), tags and genres, an edit form generated
 * from /api/fields, and "move to trash". The hide toggle and the hidden icons only exist when the entry has the
 * `hidden` property, i.e. in full mode. Entries with a TMDB id link to the comparison screen ("Refresh from TMDB").
 */
@Component({
  selector: 'app-detail-page',
  imports: [MatButtonModule, MatChipsModule, MatSlideToggleModule, RouterLink, EntryFormComponent, HiddenIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './detail.page.html',
  styleUrl: './detail.page.scss',
})
export class DetailPage implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly entries = inject(EntryService);
  private readonly fieldService = inject(FieldService);
  private readonly labelService = inject(LabelService);

  readonly entry = signal<Entry | null>(null);
  readonly notFound = signal(false);
  readonly editing = signal(false);
  readonly busy = signal(false);
  readonly errors = signal<FieldErrors>({});
  readonly tagSuggestions = signal<Label[]>([]);
  readonly genreSuggestions = signal<Label[]>([]);
  protected readonly fields = this.fieldService.fields;
  /** The entry's fields as form values. */
  protected readonly initial = computed(() => {
    const e = this.entry();
    return e ? fieldValuesOf(e) : {};
  });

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
      .filter((f) => f.widget !== 'chips' && f.key !== 'hidden' && f.key !== 'title' && e.fieldStates[f.key])
      .map((f) => {
        const value = fieldValueOf(e, f.key)!;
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

  save(request: EntryRequest): void {
    const e = this.entry();
    if (!e) {
      return;
    }
    this.busy.set(true);
    this.entries.update(e.id, request).subscribe({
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
      this.entries.update(e.id, { hidden }).subscribe((updated) => this.entry.set(updated));
    }
  }

  searchLabels(search: LabelSearch): void {
    const target = search.kind === 'tag' ? this.tagSuggestions : this.genreSuggestions;
    this.labelService.search(search.kind, search.query).subscribe({ next: (list) => target.set(list), error: () => undefined });
  }

  moveToTrash(): void {
    const e = this.entry();
    if (e) {
      this.entries.delete(e.id).subscribe(() => void this.router.navigateByUrl('/'));
    }
  }
}
