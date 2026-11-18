import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router } from '@angular/router';
import { EntryFormComponent, LabelSearch } from '../../components/entry-form/entry-form.component';
import { SimilarEntriesComponent } from '../../components/similar-entries/similar-entries.component';
import { TmdbPreviewComponent } from '../../components/tmdb-preview/tmdb-preview.component';
import { TmdbResultsComponent } from '../../components/tmdb-results/tmdb-results.component';
import { EntryRequest, FieldErrors } from '../../models/entry.model';
import { EntryType, FieldValue } from '../../models/field.model';
import { SimilarEntry, TmdbSearchResult, TmdbValues } from '../../models/tmdb.model';
import { EntryService } from '../../services/entry.service';
import { FieldService } from '../../services/field.service';
import { LabelService } from '../../services/label.service';
import { TmdbService } from '../../services/tmdb.service';
import { errorsOf, known } from '../../utils/field-values';
import { labelSuggestions } from '../../utils/label-suggestions';
import { TMDB_ATTRIBUTION, tmdbErrorOf } from '../../utils/tmdb-values';

/** The steps of the add flow; `manual` is the "Skip TMDB" path. */
export type AddStep = 'title' | 'search' | 'tmdbCheck' | 'preview' | 'manual';

/**
 * The add stepper:
 * 1. title check: possible duplicates by title (`/api/entries/similar`), "This is a new entry" or open the existing one
 * 2. TMDB search: pick a result, or "Skip TMDB" for manual entry (also offered when TMDB is not configured or down)
 * 3. TMDB id check: a stronger warning when an entry with the same TMDB id exists
 * 4. preview: apply / overwrite / unknown per field, the status, and a live card
 * 5. save: a normal POST /api/entries
 * Both duplicate checks are warnings, never blocks.
 */
@Component({
  selector: 'app-add-page',
  imports: [
    MatButtonModule,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    EntryFormComponent,
    SimilarEntriesComponent,
    TmdbResultsComponent,
    TmdbPreviewComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './add.page.html',
  styleUrl: './add.page.scss',
})
export class AddPage implements OnInit {
  private readonly entries = inject(EntryService);
  private readonly tmdb = inject(TmdbService);
  private readonly fieldService = inject(FieldService);
  private readonly labelService = inject(LabelService);
  private readonly router = inject(Router);

  protected readonly attribution = TMDB_ATTRIBUTION;
  protected readonly stepLabels: { step: AddStep; label: string }[] = [
    { step: 'title', label: 'Title' },
    { step: 'search', label: 'TMDB' },
    { step: 'tmdbCheck', label: 'Check' },
    { step: 'preview', label: 'Preview' },
  ];

  readonly step = signal<AddStep>('title');
  readonly type = signal<EntryType>('MOVIE');
  readonly title = signal('');
  readonly loading = signal(false);
  /** Possible duplicates by title; null = not checked yet. */
  readonly similar = signal<SimilarEntry[] | null>(null);
  readonly results = signal<TmdbSearchResult[] | null>(null);
  readonly tmdbError = signal<string | null>(null);
  readonly sameTmdbId = signal<SimilarEntry[]>([]);
  readonly preview = signal<TmdbValues | null>(null);
  readonly errors = signal<FieldErrors>({});
  readonly busy = signal(false);
  private readonly labels = labelSuggestions(this.labelService.search.bind(this.labelService));
  readonly tagSuggestions = this.labels.tags;
  readonly genreSuggestions = this.labels.genres;
  /** The TMDB result waiting for "Add it anyway" after the TMDB id warning. */
  private pendingPick: TmdbSearchResult | null = null;
  protected readonly fields = this.fieldService.fields;
  /** The hide toggle exists only for full-mode sessions (the field list has `hidden`). */
  protected readonly hiddenDefault = computed(() => (this.fieldService.canHide() ? false : undefined));
  /** The preview's toggle starts ticked when the full-mode preview says so (TMDB flags the title adult or softcore). */
  protected readonly previewHidden = computed(() =>
    this.fieldService.canHide() ? (this.preview()?.hidden ?? false) : undefined,
  );
  protected readonly manualInitial = computed<Record<string, FieldValue>>(() => {
    const title = this.title().trim();
    const initial: Record<string, FieldValue> = {};
    if (title) {
      initial['title'] = known(title);
    }
    return initial;
  });

  ngOnInit(): void {
    this.fieldService.load().subscribe({ error: () => undefined });
  }

  setType(type: EntryType): void {
    this.type.set(type);
    this.similar.set(null);
  }

  setTitle(title: string): void {
    this.title.set(title);
    this.similar.set(null);
  }

  /** Step 1: the duplicate check by title. Goes straight on to TMDB when nothing similar exists. */
  checkTitle(): void {
    const title = this.title().trim();
    if (!title) {
      return;
    }
    this.loading.set(true);
    this.entries.similar({ title, type: this.type() }).subscribe({
      next: (list) => {
        this.loading.set(false);
        this.similar.set(list);
        if (list.length === 0) {
          this.searchTmdb();
        }
      },
      error: () => {
        // the check is only a warning; go on without it
        this.loading.set(false);
        this.searchTmdb();
      },
    });
  }

  /** Step 2: TMDB search with the title. */
  searchTmdb(): void {
    this.step.set('search');
    this.results.set(null);
    this.tmdbError.set(null);
    this.loading.set(true);
    this.tmdb.search(this.title().trim(), this.type()).subscribe({
      next: (list) => {
        this.loading.set(false);
        this.results.set(list);
      },
      error: (err: unknown) => {
        this.loading.set(false);
        this.tmdbError.set(tmdbErrorOf(err));
      },
    });
  }

  /** Step 3: the TMDB id check; shows the stronger warning only when an entry with this TMDB id exists. */
  pick(result: TmdbSearchResult): void {
    this.loading.set(true);
    this.entries.similar({ type: result.type, tmdbId: result.tmdbId }).subscribe({
      next: (list) => {
        const same = list.filter((m) => m.sameTmdbId);
        this.loading.set(false);
        this.sameTmdbId.set(same);
        if (same.length) {
          this.preview.set(null);
          this.pendingPick = result;
          this.step.set('tmdbCheck');
        } else {
          this.loadPreview(result);
        }
      },
      error: () => {
        this.loading.set(false);
        this.loadPreview(result);
      },
    });
  }

  /** "Add it anyway" after the TMDB id warning. */
  confirmTmdbDuplicate(): void {
    if (this.pendingPick) {
      this.loadPreview(this.pendingPick);
    }
  }

  /** Step 4: the preview; saves nothing. */
  loadPreview(result: TmdbSearchResult): void {
    this.loading.set(true);
    this.tmdbError.set(null);
    this.errors.set({});
    this.tmdb.preview(result.tmdbId, result.type).subscribe({
      next: (values) => {
        this.loading.set(false);
        this.preview.set(values);
        this.step.set('preview');
      },
      error: (err: unknown) => {
        this.loading.set(false);
        this.tmdbError.set(tmdbErrorOf(err));
        this.step.set('search');
      },
    });
  }

  /** "Skip TMDB": the manual form, with the title already filled in. */
  skipTmdb(): void {
    this.errors.set({});
    this.step.set('manual');
  }

  backToTitle(): void {
    this.step.set('title');
    this.similar.set(null);
  }

  backToResults(): void {
    this.step.set('search');
    if (this.results() === null && this.tmdbError() === null) {
      this.searchTmdb();
    }
  }

  /** Step 5: a normal create. */
  create(request: EntryRequest): void {
    this.busy.set(true);
    this.entries.create(request).subscribe({
      next: (e) => void this.router.navigate(['/entries', e.id]),
      error: (err: unknown) => {
        this.busy.set(false);
        this.errors.set(errorsOf(err));
      },
    });
  }

  searchLabels(search: LabelSearch): void {
    this.labels.search(search.kind, search.query);
  }

  back(): void {
    void this.router.navigateByUrl('/');
  }

  protected stepIndex(step: AddStep): number {
    return this.stepLabels.findIndex((s) => s.step === step);
  }
}
