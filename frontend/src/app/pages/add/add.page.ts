import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  OnInit,
  afterRenderEffect,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { Router } from '@angular/router';
import { EntryFormComponent, LabelSearch } from '../../components/entry-form/entry-form.component';
import { SegmentedControlComponent, SegmentedOption } from '../../components/segmented-control/segmented-control.component';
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
import { TrailerService } from '../../services/trailer.service';
import { errorsOf, known } from '../../utils/field-values';
import { labelSuggestions } from '../../utils/label-suggestions';
import { TMDB_ATTRIBUTION, tmdbErrorOf } from '../../utils/tmdb-values';

/** The steps of the add flow; `manual` is the "Skip TMDB" path. */
export type AddStep = 'title' | 'search' | 'tmdbCheck' | 'preview' | 'manual';

/** The order of the steps, for the direction of the step slide (forward from the right, back from the left). */
const STEP_ORDER: Record<AddStep, number> = { title: 0, search: 1, manual: 2, tmdbCheck: 2, preview: 3 };

/** Movie / Series: the sliding control of the Title step and of Add by hand. */
export const TYPE_OPTIONS: SegmentedOption<EntryType>[] = [
  { value: 'MOVIE', label: 'Movie', icon: 'movie' },
  { value: 'SERIES', label: 'Series', icon: 'tv' },
];

/** What the add dialog closes with after saving: the library then opens the new entry (step 17). */
export interface AddResult {
  entryId: string;
}

/**
 * The add flow, the content of the library's add dialog (step 17, plan.md → Feature 4 "Add flow" and Feature 9 "Add
 * dialog"; not a routed page). It calls services, so it is a page-level class, not a component:
 * 1. Title: Movie or Series and the title; possible duplicates by title (`/api/entries/similar`) show as a note, and
 *    the button then reads "This is a new entry"
 * 2. TMDB: pick a result, or "Skip TMDB" for manual entry (also offered when TMDB is not configured or down)
 * 3. the TMDB id check: a stronger warning when an entry with the same TMDB id exists (a step of its own until 18.9)
 * 4. the data screen: apply / overwrite / unknown per field, the status; Create (a normal POST /api/entries)
 * Both duplicate checks are warnings, never blocks. Every step change moves the focus to the new step's heading.
 */
@Component({
  selector: 'app-add-page',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    EntryFormComponent,
    SegmentedControlComponent,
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
  private readonly trailers = inject(TrailerService);
  /** The dialog this page is the content of; without one (a spec) saving navigates itself. */
  private readonly dialogRef = inject<MatDialogRef<AddPage, AddResult>>(MatDialogRef, { optional: true });

  protected readonly attribution = TMDB_ATTRIBUTION;
  protected readonly typeOptions = TYPE_OPTIONS;
  /**
   * The step indicator: 1 Title · 2 TMDB · 3 Check · 4 Preview. Until step 18.9 the same-TMDB-id warning
   * (`tmdbCheck`) is still a step of its own and counts as Check, today's data screen (`preview`) as Preview.
   */
  protected readonly stepLabels: { step: AddStep; label: string }[] = [
    { step: 'title', label: 'Title' },
    { step: 'search', label: 'TMDB' },
    { step: 'tmdbCheck', label: 'Check' },
    { step: 'preview', label: 'Preview' },
  ];

  readonly step = signal<AddStep>('title');
  /** Which way the last step change went: the new step slides in from the right (forward) or the left (back). */
  protected readonly direction = signal<'forward' | 'back'>('forward');
  readonly type = signal<EntryType>('MOVIE');
  readonly title = signal('');
  readonly loading = signal(false);
  /** Possible duplicates by title; null = not checked yet. */
  readonly similar = signal<SimilarEntry[] | null>(null);
  readonly results = signal<TmdbSearchResult[] | null>(null);
  readonly tmdbError = signal<string | null>(null);
  /** The TMDB result whose card is outlined (`aria-pressed`) while its data loads. */
  readonly pickedId = signal<number | null>(null);
  readonly sameTmdbId = signal<SimilarEntry[]>([]);
  readonly preview = signal<TmdbValues | null>(null);
  readonly errors = signal<FieldErrors>({});
  readonly busy = signal(false);
  private readonly labels = labelSuggestions(this.labelService.search.bind(this.labelService));
  readonly tagSuggestions = this.labels.tags;
  readonly genreSuggestions = this.labels.genres;
  readonly composerSuggestions = this.labels.composers;
  /** The TMDB result waiting for "Add it anyway" after the TMDB id warning. */
  private pendingPick: TmdbSearchResult | null = null;
  /** The result whose data failed to load, so "Try again" loads it again; null after a failed search. */
  private failedPick: TmdbSearchResult | null = null;
  /** The current step's heading; it takes the focus on every step change (not when the dialog opens). */
  private readonly stepHeading = viewChild<ElementRef<HTMLElement>>('stepHeading');
  private lastHeading: HTMLElement | null = null;
  protected readonly fields = this.fieldService.fields;
  protected readonly manualInitial = computed<Record<string, FieldValue>>(() => {
    const title = this.title().trim();
    const initial: Record<string, FieldValue> = {};
    if (title) {
      initial['title'] = known(title);
    }
    return initial;
  });

  constructor() {
    afterRenderEffect(() => {
      const heading = this.stepHeading()?.nativeElement ?? null;
      if (heading && heading !== this.lastHeading) {
        // The first heading is the one the dialog opens with; the dialog puts the focus into the title input then.
        if (this.lastHeading) {
          heading.focus();
        }
        this.lastHeading = heading;
      }
    });
  }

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

  /**
   * The Title step's primary button: "Next" runs the duplicate check; while the possible-duplicate note shows, the
   * button reads "This is a new entry" and goes on to TMDB.
   */
  next(): void {
    if (this.similar()?.length) {
      this.searchTmdb();
    } else {
      this.checkTitle();
    }
  }

  /** Step 1: the duplicate check by title. Goes straight on to TMDB when nothing similar exists. */
  checkTitle(): void {
    const title = this.title().trim();
    if (!title || this.loading()) {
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
    this.goTo('search');
    this.results.set(null);
    this.tmdbError.set(null);
    this.pickedId.set(null);
    this.failedPick = null;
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
    if (this.loading()) {
      return;
    }
    this.pickedId.set(result.tmdbId);
    this.loading.set(true);
    this.entries.similar({ type: result.type, tmdbId: result.tmdbId }).subscribe({
      next: (list) => {
        const same = list.filter((m) => m.sameTmdbId);
        this.loading.set(false);
        this.sameTmdbId.set(same);
        if (same.length) {
          this.preview.set(null);
          this.pendingPick = result;
          this.pickedId.set(null);
          this.goTo('tmdbCheck');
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

  /** Step 4: the preview; saves nothing. A failure shows the error note in the TMDB step. */
  loadPreview(result: TmdbSearchResult): void {
    this.loading.set(true);
    this.tmdbError.set(null);
    this.failedPick = null;
    this.pickedId.set(result.tmdbId);
    this.errors.set({});
    this.tmdb.preview(result.tmdbId, result.type).subscribe({
      next: (values) => {
        this.loading.set(false);
        this.pickedId.set(null);
        this.preview.set(values);
        this.goTo('preview');
      },
      error: (err: unknown) => {
        this.loading.set(false);
        this.pickedId.set(null);
        this.tmdbError.set(tmdbErrorOf(err));
        this.failedPick = result;
        this.goTo('search');
      },
    });
  }

  /** The error note's "Try again": the data of the failed pick again, or the search. */
  retry(): void {
    if (this.failedPick) {
      this.loadPreview(this.failedPick);
    } else {
      this.searchTmdb();
    }
  }

  /** The error note's "Back": after a failed pick to the results, after a failed search to the Title step. */
  errorBack(): void {
    if (this.failedPick && this.results() !== null) {
      this.failedPick = null;
      this.tmdbError.set(null);
    } else {
      this.backToTitle();
    }
  }

  /** "Skip TMDB": the manual form, with the title already filled in. */
  skipTmdb(): void {
    this.errors.set({});
    this.goTo('manual');
  }

  backToTitle(): void {
    this.goTo('title');
    this.similar.set(null);
  }

  backToResults(): void {
    this.goTo('search');
    this.pickedId.set(null);
    if (this.results() === null && this.tmdbError() === null) {
      this.searchTmdb();
    }
  }

  /** Step 5: a normal create. */
  create(request: EntryRequest): void {
    this.busy.set(true);
    this.entries.create(request).subscribe({
      next: (e) => this.opened(e.id),
      error: (err: unknown) => {
        this.busy.set(false);
        this.errors.set(errorsOf(err));
      },
    });
  }

  searchLabels(search: LabelSearch): void {
    this.labels.search(search.kind, search.query);
  }

  /** Plays a trailer key in the overlay (step 16): TMDB's, or a link as typed; nothing is saved. */
  playTrailer(key: string, title?: string): void {
    this.trailers.open(key, title);
  }

  /** Cancel: closes the dialog, the library stays as it was. */
  back(): void {
    if (this.dialogRef) {
      this.dialogRef.close();
    } else {
      void this.router.navigateByUrl('/');
    }
  }

  /** The new entry is saved: the dialog closes and hands its id to the library, which opens the entry's page. */
  private opened(entryId: string): void {
    if (this.dialogRef) {
      this.dialogRef.close({ entryId });
    } else {
      void this.router.navigate(['/entries', entryId]);
    }
  }

  /** Changes the step; the slide's direction follows the order of the steps. */
  private goTo(step: AddStep): void {
    const from = this.step();
    if (from !== step) {
      this.direction.set(STEP_ORDER[step] < STEP_ORDER[from] ? 'back' : 'forward');
    }
    this.step.set(step);
  }

  protected stepIndex(step: AddStep): number {
    return this.stepLabels.findIndex((s) => s.step === step);
  }
}
