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
import { catchError, forkJoin, map, of, switchMap } from 'rxjs';
import { AddPreviewComponent } from '../../components/add-preview/add-preview.component';
import { EntryFormComponent, LabelSearch } from '../../components/entry-form/entry-form.component';
import { SegmentedControlComponent, SegmentedOption } from '../../components/segmented-control/segmented-control.component';
import { SimilarEntriesComponent } from '../../components/similar-entries/similar-entries.component';
import { CheckResult, TmdbCheckComponent } from '../../components/tmdb-check/tmdb-check.component';
import { TmdbResultsComponent } from '../../components/tmdb-results/tmdb-results.component';
import { EntryRequest, FieldErrors } from '../../models/entry.model';
import { RankingStatus } from '../../models/ranking.model';
import { EntryType, FieldValue } from '../../models/field.model';
import { SimilarEntry, TmdbSearchResult, TmdbValues } from '../../models/tmdb.model';
import { EntryService } from '../../services/entry.service';
import { FieldService } from '../../services/field.service';
import { LabelService } from '../../services/label.service';
import { RankingService } from '../../services/ranking.service';
import { TmdbService } from '../../services/tmdb.service';
import { TrailerService } from '../../services/trailer.service';
import { WatchService } from '../../services/watch.service';
import { causeOf, fieldErrorsOf, readableErrors } from '../../utils/api-error';
import { localDate } from '../../utils/dates';
import { errorsOf, known } from '../../utils/field-values';
import { labelSuggestions } from '../../utils/label-suggestions';
import { prefersReducedMotion } from '../../utils/motion';
import { isRankable } from '../../utils/score-format';
import { TMDB_ATTRIBUTION, tmdbErrorOf } from '../../utils/tmdb-values';
import { START_NOTE_STATE, StartProgress, startFailedNote } from '../../utils/watch-format';

/** The steps of the add flow; `manual` is the "Skip TMDB" path. */
export type AddStep = 'title' | 'search' | 'check' | 'preview' | 'manual';

/** The order of the steps, for the direction of the step slide (forward from the right, back from the left). */
const STEP_ORDER: Record<AddStep, number> = { title: 0, search: 1, manual: 2, check: 2, preview: 3 };

/** How long the strong warning takes to collapse (plan.md → Feature 9: about 300 ms; the slow motion token). */
export const WARNING_COLLAPSE_MS = 300;

/** Movie / Series: the sliding control of the Title step and of Add by hand. */
export const TYPE_OPTIONS: SegmentedOption<EntryType>[] = [
  { value: 'MOVIE', label: 'Movie', icon: 'movie' },
  { value: 'SERIES', label: 'Series', icon: 'tv' },
];

/**
 * What the add dialog closes with after saving: the library then opens the new entry (step 17), passing `note` (the
 * watchthrough could not be started, decision U7) in the navigation state under `START_NOTE_STATE`. `ranking` (step
 * 23.8): the new entry is eligible for the ranking (created as Watched, or a series started as Watching), so the library
 * opens its rounds; `before` is the ranking status read before the create (ranking-spec 14.2, `newEntryRounds`).
 */
export interface AddResult {
  entryId: string;
  note?: string;
  ranking?: { before: RankingStatus | null };
}

/**
 * The add flow, the content of the library's add dialog (step 17, plan.md → Feature 4 "Add flow" and Feature 9 "Add
 * dialog"; not a routed page). It calls services, so it is a page-level class, not a component:
 * 1. Title: Movie or Series and the title; possible duplicates by title (`/api/entries/similar`) show as a note, and
 *    the button then reads "This is a new entry"
 * 2. TMDB: pick a result, or "Skip TMDB" for manual entry (also offered when TMDB is not configured or down)
 * 3. Check (`tmdb-check`): TMDB's data with a take switch per row, the status, genres, cast; the TMDB id check is
 *    loaded together with the data, and the strong warning (an entry with the same TMDB id) sits at the top of the
 *    step until "This is a new entry" dismisses it, which it stays for that TMDB title while the dialog is open.
 *    Its Next emits the request and the card; the Check step stays mounted (`offstage`, `inert`) while
 * 4. Preview shows them, so Back finds it as it was. Create there posts the request; with Watching (a series, decision
 *    U7) it then starts the watchthrough (the local day, the Check step's season and episode). A failed start still
 *    opens the entry, with a note; nothing is deleted or retried. With Watched the request carries `lastWatchedOn`,
 *    which the backend logs in the same create (a watch event or a finished watchthrough).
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
    AddPreviewComponent,
    EntryFormComponent,
    SegmentedControlComponent,
    SimilarEntriesComponent,
    TmdbResultsComponent,
    TmdbCheckComponent,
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
  private readonly watch = inject(WatchService);
  private readonly ranking = inject(RankingService);
  /** The dialog this page is the content of; without one (a spec) saving navigates itself. */
  private readonly dialogRef = inject<MatDialogRef<AddPage, AddResult>>(MatDialogRef, { optional: true });

  protected readonly attribution = TMDB_ATTRIBUTION;
  protected readonly typeOptions = TYPE_OPTIONS;
  /** The step indicator: 1 Title · 2 TMDB · 3 Check · 4 Preview. */
  protected readonly stepLabels: { step: AddStep; label: string }[] = [
    { step: 'title', label: 'Title' },
    { step: 'search', label: 'TMDB' },
    { step: 'check', label: 'Check' },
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
  /** Visible entries with the picked title's TMDB id: the strong warning at the top of Check. */
  readonly sameTmdbId = signal<SimilarEntry[]>([]);
  /** The TMDB ids whose strong warning was dismissed ("This is a new entry"); kept while the dialog is open. */
  readonly dismissedTmdbIds = signal<ReadonlySet<number>>(new Set());
  /** The dismissed warning is still collapsing (its 300 ms). */
  protected readonly warningCollapsing = signal(false);
  readonly preview = signal<TmdbValues | null>(null);
  readonly errors = signal<FieldErrors>({});
  /** What the Check step's Next emitted: the Preview step shows it and Create posts it. */
  readonly checked = signal<CheckResult | null>(null);
  /** A failed create's errors as lines for the Preview step (the fields by their labels). */
  protected readonly errorLines = computed(() =>
    readableErrors(this.errors(), (key) => this.fieldService.field(key)?.label),
  );
  readonly busy = signal(false);
  private readonly labels = labelSuggestions(this.labelService.search.bind(this.labelService));
  readonly tagSuggestions = this.labels.tags;
  readonly genreSuggestions = this.labels.genres;
  readonly studioSuggestions = this.labels.studios;
  readonly networkSuggestions = this.labels.networks;
  readonly composerSuggestions = this.labels.composers;
  readonly filmmakerSuggestions = this.labels.filmmakers;
  /** The result whose data failed to load, so "Try again" loads it again; null after a failed search. */
  private failedPick: TmdbSearchResult | null = null;
  /**
   * The current step's heading; it takes the focus on every step change (not when the dialog opens). The Check step's
   * own heading stays in the DOM while Preview shows, so it has its own reference.
   */
  private readonly stepHeading = viewChild<ElementRef<HTMLElement>>('stepHeading');
  private readonly checkHeading = viewChild<ElementRef<HTMLElement>>('checkHeading');
  private readonly currentHeading = computed(() =>
    this.step() === 'check' ? this.checkHeading() : this.stepHeading(),
  );
  private lastHeading: HTMLElement | null = null;
  protected readonly fields = this.fieldService.fields;
  /** The strong warning shows: an entry with this TMDB id exists and the warning is not dismissed (or still collapsing). */
  protected readonly warningShown = computed(() => {
    const values = this.preview();
    return !!values && this.sameTmdbId().length > 0 && (!this.warningDismissed() || this.warningCollapsing());
  });
  protected readonly warningDismissed = computed(() => {
    const values = this.preview();
    return !!values && this.dismissedTmdbIds().has(values.tmdbId);
  });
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
      const heading = this.currentHeading()?.nativeElement ?? null;
      if (heading && heading !== this.lastHeading) {
        // The first heading is the one the dialog opens with; the dialog puts the focus into the title input then.
        // Each step starts at its top: without this the dialog kept the old step's scroll offset (Preview opened
        // with the step bar scrolled away), since the focus scrolled while the old step still took space.
        if (this.lastHeading) {
          const content = heading.closest('.add-content');
          if (content) {
            content.scrollTop = 0;
          }
          heading.focus({ preventScroll: true });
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

  /** A picked TMDB result: its data for the Check step (a pick while something loads is ignored). */
  pick(result: TmdbSearchResult): void {
    if (this.loading()) {
      return;
    }
    this.loadPreview(result);
  }

  /**
   * Step 3: TMDB's data and the TMDB id check together; saves nothing. The check is only a warning: when it fails, the
   * Check step shows no warning. A failure of the data shows the error note in the TMDB step.
   */
  loadPreview(result: TmdbSearchResult): void {
    this.loading.set(true);
    this.tmdbError.set(null);
    this.failedPick = null;
    this.pickedId.set(result.tmdbId);
    this.errors.set({});
    this.checked.set(null);
    forkJoin({
      values: this.tmdb.preview(result.tmdbId, result.type),
      same: this.entries
        .similar({ type: result.type, tmdbId: result.tmdbId })
        .pipe(catchError(() => of([] as SimilarEntry[]))),
    }).subscribe({
      next: ({ values, same }) => {
        this.loading.set(false);
        this.pickedId.set(null);
        this.sameTmdbId.set(same.filter((m) => m.sameTmdbId));
        this.warningCollapsing.set(false);
        this.preview.set(values);
        this.goTo('check');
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

  /**
   * The strong warning's "This is a new entry": it collapses (about 300 ms, at once under reduced motion) and stays
   * dismissed for this TMDB title while the dialog is open. The focus goes to the step's heading (the button is gone).
   */
  dismissWarning(): void {
    const values = this.preview();
    if (!values) {
      return;
    }
    this.dismissedTmdbIds.update((ids) => new Set([...ids, values.tmdbId]));
    this.currentHeading()?.nativeElement.focus();
    if (prefersReducedMotion()) {
      return;
    }
    this.warningCollapsing.set(true);
    setTimeout(() => this.warningCollapsing.set(false), WARNING_COLLAPSE_MS);
  }

  /** The Check step's Next: its request and card go to the Preview step (the Check step stays as it is). */
  toPreview(result: CheckResult): void {
    this.checked.set(result);
    this.errors.set({});
    this.goTo('preview');
  }

  /** Preview's Back: the Check step again, with everything as it was. */
  backToCheck(): void {
    this.goTo('check');
  }

  /** Preview's Create: posts exactly the Check step's request, then starts the watchthrough for Watching. */
  createChecked(): void {
    const result = this.checked();
    if (result) {
      this.create(result.request, result.start);
    }
  }

  /**
   * Creates the entry (Preview or Add by hand). With `start` (Watching, a series: decision U7) the request carries the
   * status Watchlist and the watchthrough is started afterwards on the user's local day (review R37) at the given
   * season and episode, which sets the status to Watched. If that start fails, the entry stays on the watchlist and
   * opens with the note; nothing is deleted or retried. A failed create keeps the dialog open with its errors.
   */
  create(request: EntryRequest, start: StartProgress | null = null): void {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.errors.set({});
    // Created as Watched (with its Last watched log) or started as Watching, the entry becomes eligible for the
    // ranking (step 23.8): the status is read first, while it still describes only the other entries (spec 14.2); a
    // failed read only means 1 round.
    const eligible = !!request.lastWatchedOn || start !== null;
    const before = eligible ? this.ranking.status().pipe(catchError(() => of(null))) : of(null);
    before
      .pipe(switchMap((status) => this.entries.create(request).pipe(map((e) => ({ e, status })))))
      .subscribe({
        next: ({ e, status }) => {
          if (start) {
            this.startWatchthrough(e.id, start, status);
          } else {
            this.opened(e.id, undefined, isRankable(e) ? { before: status } : undefined);
          }
        },
        error: (err: unknown) => {
          this.busy.set(false);
          this.errors.set(errorsOf(err));
        },
      });
  }

  private startWatchthrough(entryId: string, start: StartProgress, before: RankingStatus | null): void {
    this.watch.start(entryId, { startedOn: localDate(), ...start }).subscribe({
      // a watchthrough is watch history: the series takes part in the ranking now
      next: () => this.opened(entryId, undefined, { before }),
      error: (err: unknown) => this.opened(entryId, startFailedNote(startFailureCause(err))),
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

  /**
   * The new entry is saved: the dialog closes and hands its id (and the note, if any) to the library, which opens the
   * entry's page; `ranking` tells the library to open the new entry's ranking rounds.
   */
  private opened(entryId: string, note?: string, ranking?: AddResult['ranking']): void {
    if (this.dialogRef) {
      this.dialogRef.close({ entryId, ...(note ? { note } : {}), ...(ranking ? { ranking } : {}) });
    } else if (note) {
      void this.router.navigate(['/entries', entryId], { state: { [START_NOTE_STATE]: note } });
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

/** Why the start failed, in words: the field errors of a 400 as lines, else the status' cause. */
function startFailureCause(err: unknown): string {
  const fields = fieldErrorsOf(err);
  if (fields) {
    return readableErrors(fields).join(' ');
  }
  return causeOf(err) ?? 'the server gave no reason';
}
