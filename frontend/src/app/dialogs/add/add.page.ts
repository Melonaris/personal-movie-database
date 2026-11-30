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
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { Router } from '@angular/router';
import { Observable, Subject, catchError, firstValueFrom, forkJoin, map, of, switchMap, tap } from 'rxjs';
import { AddChoiceComponent } from '../../components/add-choice/add-choice.component';
import { AddPreviewComponent } from '../../components/add-preview/add-preview.component';
import { CollectionFillComponent, FillItem, entryDetail } from '../../components/collection-fill/collection-fill.component';
import { CollectionFormComponent } from '../../components/collection-form/collection-form.component';
import { ConfirmDialogData, askConfirm } from '../../components/confirm-dialog/confirm-dialog.component';
import { EntryFormComponent, LabelSearch } from '../../components/entry-form/entry-form.component';
import { SegmentedControlComponent, SegmentedOption } from '../../components/segmented-control/segmented-control.component';
import { ShortsPreviewComponent, shortsPreviewConfig } from '../../components/shorts-preview/shorts-preview.component';
import { SimilarEntriesComponent } from '../../components/similar-entries/similar-entries.component';
import { CheckResult, TmdbCheckComponent } from '../../components/tmdb-check/tmdb-check.component';
import { EntryCard } from '../../components/entry-card/entry-card.component';
import { TmdbResultsComponent } from '../../components/tmdb-results/tmdb-results.component';
import { Collection, CollectionCreateRequest, CollectionDetail } from '../../models/collection.model';
import { Entry, EntryRequest, FieldErrors } from '../../models/entry.model';
import { RankingStatus } from '../../models/ranking.model';
import { EntryType, FieldValue } from '../../models/field.model';
import { ShortPreviewRequest, ShortTitle } from '../../models/short.model';
import { SimilarEntry, TmdbSearchResult, TmdbValues } from '../../models/tmdb.model';
import { CollectionService } from '../../services/collection.service';
import { EntryService } from '../../services/entry.service';
import { FieldService } from '../../services/field.service';
import { LabelService } from '../../services/label.service';
import { RankingService } from '../../services/ranking.service';
import { SearchService } from '../../services/search.service';
import { ShortService } from '../../services/short.service';
import { TmdbService } from '../../services/tmdb.service';
import { TrailerService } from '../../services/trailer.service';
import { WatchService } from '../../services/watch.service';
import { causeOf, failureMessage, fieldErrorsOf, readableErrors } from '../../utils/api-error';
import { entryProblem, fittingCollections, fittingEntries } from '../../utils/collection-flag';
import { CollectionFormValue } from '../../utils/collection-form';
import { collectionNames, isCollectionsKey, refusedCollections, withoutCollectionErrors } from '../../utils/entry-collections';
import { ancestorIds, membersText } from '../../utils/collection-graph';
import { typeYearText } from '../../utils/field-format';
import { fullDate, localDate } from '../../utils/dates';
import { closeGuard } from '../../utils/dialog-close';
import { errorsOf, known } from '../../utils/field-values';
import { labelSuggestions } from '../../utils/label-suggestions';
import { prefersReducedMotion } from '../../utils/motion';
import { isRankable } from '../../utils/score-format';
import { TMDB_ATTRIBUTION, tmdbErrorOf } from '../../utils/tmdb-values';
import { START_NOTE_STATE, StartProgress, startFailedNote } from '../../utils/watch-format';

/**
 * The steps of the add wizard: the choice, the New collection step and Fill (step 28.10), then the entry steps; `manual`
 * is the "Skip TMDB" path.
 */
export type AddStep = 'choice' | 'collection' | 'fill' | 'title' | 'search' | 'check' | 'preview' | 'manual';

/** The order of the steps, for the direction of the step slide (forward from the right, back from the left). */
const STEP_ORDER: Record<AddStep, number> = {
  choice: -3,
  collection: -2,
  fill: -1,
  title: 0,
  search: 1,
  manual: 2,
  check: 2,
  preview: 3,
};

/** The steps that make one entry (Title → TMDB → Check → Preview, or Add by hand). */
const ENTRY_STEPS: readonly AddStep[] = ['title', 'search', 'check', 'preview', 'manual'];

/**
 * What the wizard adds (the choice, step 28.10): one entry (today's flow), several entries one after another, or a
 * collection (the entry steps then run in collection mode: the new entry becomes a member).
 */
export type AddMode = 'one' | 'several' | 'collection';

/**
 * Where the opener starts the wizard (step 28.10): the choice (`+ Add`), the New collection step (+ New collection;
 * New sub-collection… with `parent`, which presets and locks the flag), Fill for an existing `collection` (the
 * collection page's Add entries), or (step 33) One entry with the TMDB title `tmdb` already picked (the entry page's
 * Similar overlay: Add to library).
 */
export interface AddDialogData {
  start?: 'choice' | 'collection' | 'fill' | 'tmdb';
  /**
   * `start: 'tmdb'`: the TMDB title to add, as if it had been picked from the search results; `title` (optional)
   * fills the Title step, so Back from Check searches TMDB for it.
   */
  tmdb?: { tmdbId: number; type: EntryType; title?: string } | null;
  parent?: Collection | null;
  collection?: Collection | null;
  /**
   * Fill for an existing collection (step 28.16): only its entry part (the collection page's Add entry) or its
   * collection part (Add sub-collection); both when absent.
   */
  part?: 'entries' | 'collections';
}

/**
 * A row of Several entries' Added so far list (newest first). Since step 28.16 an entry is pending until Done: `key`
 * names its create (`new-1`, ...) and becomes the entry's id once created; only a created series whose watchthrough
 * could not start stays listed after Done (with its note).
 */
export interface AddedEntry {
  key: string;
  title: string;
  detail: string;
  /** The names of the collections chosen in its Collections row (pills). */
  collections: string[];
  /** Created by Done (it stays listed only with `note`). */
  created?: boolean;
  /** Decision U7: the watchthrough could not be started. */
  note?: string;
  /** Done could not create it: why (it stays listed, nothing else is lost). */
  error?: string;
}

/** A new entry the dialog keeps until Done / Create collection (step 28.16): the request and the watchthrough start. */
interface PendingEntry {
  request: EntryRequest;
  start: StartProgress | null;
  shorts: string[];
}

/** A new sub-collection made inside Add sub-collection, kept until Done (step 28.16): its values and members. */
interface PendingCollection {
  form: CollectionFormValue;
  /** Its chosen members, oldest first (new entries among them are in `pendingEntries`). */
  members: FillItem[];
}

/** Fill for an existing collection while a new sub-collection of it is being made (its New collection step and Fill). */
interface FillStash {
  target: Collection;
  detail: CollectionDetail | null;
  chosen: FillItem[];
}

/** What a pending entry's create came to. */
type CreateOutcome = { entry: Entry; note?: string } | { error: string };

/** Ends a start note in the wizard's lists: the entry's page is where it is started. */
const START_ON_PAGE = 'Start it on its page.';

/** The library search of the Fill step: at most this many rows. */
export const FILL_RESULTS = 10;

/** How long the strong warning takes to collapse (plan.md → Feature 9: about 300 ms; the slow motion token). */
export const WARNING_COLLAPSE_MS = 300;

/** Movie / Series: the sliding control of the Title step and of Add by hand. */
export const TYPE_OPTIONS: SegmentedOption<EntryType>[] = [
  { value: 'MOVIE', label: 'Movie', icon: 'movie' },
  { value: 'SERIES', label: 'Series', icon: 'tv' },
];

/**
 * What the add dialog closes with (also when it is closed any other way: the opener then asks `outcome()`). One entry:
 * the library then opens the new entry (step 17), passing `note` (the watchthrough could not be started, decision U7)
 * in the navigation state under `START_NOTE_STATE`; `ranking` (step 23.8): the new entry is eligible for the ranking
 * (created as Watched, or a series started as Watching), so the library opens its rounds; `before` is the ranking
 * status read before the create (ranking-spec 14.2, `newEntryRounds`). The rest is the wizard's (step 28.10).
 */
export interface AddResult {
  /** One entry: the new entry. */
  entryId?: string;
  note?: string;
  ranking?: { before: RankingStatus | null };
  /**
   * Several entries and collection mode: the entries that became eligible, in the order they were made, and the
   * ranking status read once before the first of them; the opener runs all their rounds in one overlay.
   */
  rankingRun?: { entryIds: string[]; before: RankingStatus | null };
  /** A new collection was created (the library opens its page). */
  collection?: { id: string; name: string };
  /** New entries made for a new collection that was not created: they are in the library. */
  strayEntries?: number;
  /** Something was saved that the opener shows (several entries, an existing collection's members). */
  changed?: boolean;
}

/**
 * The add wizard, the content of the add dialog (step 17, plan.md → Feature 4 "Add flow", Feature 9 "Add dialog" and,
 * since step 28.10, Feature 20 "Add dialog: a wizard"; not a routed page). It calls services, so it is dialog content,
 * not a component. It starts at the choice "What do you want to add?" (or where the opener says, `AddDialogData`):
 * - **One entry** runs the entry steps once and closes with the new entry:
 *   1. Title: Movie or Series and the title; possible duplicates by title (`/api/entries/similar`) show as a note,
 *      and the button then reads "This is a new entry"
 *   2. TMDB: pick a result, or "Skip TMDB" for manual entry (also offered when TMDB is not configured or down)
 *   3. Check (`tmdb-check`): TMDB's data with a take switch per row, the status, genres, cast; the TMDB id check is
 *      loaded together with the data, and the strong warning (an entry with the same TMDB id) sits at the top of the
 *      step until "This is a new entry" dismisses it, which it stays for that TMDB title while the dialog is open.
 *      Its Next emits the request and the card; the Check step stays mounted (`offstage`, `inert`) while
 *   4. Preview shows them, so Back finds it as it was. Create there posts the request; with Watching (a series,
 *      decision U7) it then starts the watchthrough (the local day, the Check step's season and episode). A failed
 *      start still opens the entry, with a note; nothing is deleted or retried. With Watched the request carries
 *      `lastWatchedOn`, which the backend logs in the same create (a watch event or a finished watchthrough).
 * - **Several entries** runs them again and again: after each create the Title step comes back emptied, with the
 *   Added so far list; Done (or any close) closes.
 * - **A collection**: the New collection step (`collection-form`), then Fill (`collection-fill`), whose Add a new
 *   entry runs the entry steps in collection mode (the new entry comes back as a member). Fill for an existing
 *   collection saves every add at once.
 * Several entries and collection mode read the ranking status once and hand every entry that became eligible to the
 * opener when the dialog closes (one overlay for all of them). Both duplicate checks are warnings, never blocks. Every
 * step change moves the focus to the new step's heading.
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
    AddChoiceComponent,
    AddPreviewComponent,
    CollectionFillComponent,
    CollectionFormComponent,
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
  private readonly shortService = inject(ShortService);
  private readonly snackBar = inject(MatSnackBar);
  /** The titles looked up for the Shorts rows, by key; kept while the dialog is open. */
  readonly shortTitles = signal<Readonly<Record<string, ShortTitle>>>({});
  /** The titles of the entries created here whose shorts could not be added. */
  private readonly shortsFailed: string[] = [];
  private readonly ranking = inject(RankingService);
  private readonly collectionService = inject(CollectionService);
  private readonly searchService = inject(SearchService);
  /** The dialog this page is the content of; without one (a spec) saving navigates itself. */
  private readonly dialogRef = inject<MatDialogRef<AddPage, AddResult>>(MatDialogRef, { optional: true });
  private readonly data: AddDialogData = inject<AddDialogData | null>(MAT_DIALOG_DATA, { optional: true }) ?? {};
  private readonly dialog = inject(MatDialog);

  protected readonly attribution = TMDB_ATTRIBUTION;
  protected readonly typeOptions = TYPE_OPTIONS;
  /** The step indicator: 1 Title · 2 TMDB · 3 Check · 4 Preview. */
  protected readonly stepLabels: { step: AddStep; label: string }[] = [
    { step: 'title', label: 'Title' },
    { step: 'search', label: 'TMDB' },
    { step: 'check', label: 'Check' },
    { step: 'preview', label: 'Preview' },
  ];

  /** The parent of a new sub-collection (New sub-collection…, or Add sub-collection's New sub-collection). */
  protected readonly parent = computed(() => this.stash()?.target ?? this.data.parent ?? null);
  /** Fill for an existing collection: only its entry or its collection part (step 28.16); null = both. */
  protected readonly fillPart = computed(() => (this.stash() ? null : (this.data.part ?? null)));
  /** The wizard started at the New collection step: its Back reads Cancel and closes. */
  protected readonly startedAtCollection = this.data.start === 'collection';

  readonly step = signal<AddStep>(
    this.data.start === 'fill' && this.data.collection
      ? 'fill'
      : this.data.start === 'collection'
        ? 'collection'
        : this.data.start === 'tmdb' && this.data.tmdb
          ? 'search'
          : 'choice',
  );
  readonly mode = signal<AddMode>(this.data.start === 'collection' || this.data.start === 'fill' ? 'collection' : 'one');
  /** Which way the last step change went: the new step slides in from the right (forward) or the left (back). */
  protected readonly direction = signal<'forward' | 'back'>('forward');
  readonly type = signal<EntryType>(this.data.start === 'tmdb' ? (this.data.tmdb?.type ?? 'MOVIE') : 'MOVIE');
  readonly title = signal(this.data.start === 'tmdb' ? (this.data.tmdb?.title ?? '') : '');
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
  /**
   * A failed create's errors as lines for the Preview step (the fields by their labels; the collections row's are
   * sentences already, `refusedCollections`).
   */
  protected readonly errorLines = computed(() => [
    ...readableErrors(withoutCollectionErrors(this.errors()), (key) => this.fieldService.field(key)?.label),
    ...Object.entries(this.errors())
      .filter(([key]) => isCollectionsKey(key))
      .map(([, message]) => message),
  ]);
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

  // --- several entries and collections (step 28.10) ---------------------------------------------------------------

  /** Several entries: the entries to create on Done, newest first (step 28.16). */
  readonly added = signal<AddedEntry[]>([]);
  /** Every collection the session sees (loaded when a collection step first needs them). */
  readonly allCollections = signal<Collection[]>([]);
  /** The New collection step's values as typed (before Next), so closing knows there is something to lose. */
  readonly collectionDraft = signal<CollectionFormValue | null>(null);
  /** The New collection step's values (the collection is created only by Create collection). */
  readonly collectionForm = signal<CollectionFormValue | null>(null);
  /** The create's errors that belong to the New collection step. */
  readonly formErrors = signal<Readonly<Record<string, string>>>({});
  /** Fill for an existing collection: the collection, and its detail (entry ids, children). */
  readonly target = signal<Collection | null>(this.data.start === 'fill' ? (this.data.collection ?? null) : null);
  readonly targetDetail = signal<CollectionDetail | null>(null);
  /** Fill: chosen (new collection) or added (existing one) in this dialog, newest first. */
  readonly chosen = signal<FillItem[]>([]);
  readonly fillResults = signal<Entry[] | null>(null);
  readonly fillSearching = signal(false);
  readonly fillError = signal<string | null>(null);
  /** The library search's latest text; the last one wins. */
  private readonly fillQueries = new Subject<string>();
  private collectionsLoaded = false;
  /** The ranking status read before the first eligible create of a run (undefined = not read yet). */
  private rankingBefore: RankingStatus | null | undefined = undefined;
  /** The entries of a run that became eligible, in order. */
  private readonly rankingEntries: string[] = [];
  /** Entries made for a new collection (they stay in the library whatever happens to it). */
  private made = 0;
  private createdCollection: Collection | null = null;
  private changed = false;
  /** The new entries (and new sub-collections) waiting for Done / Create collection, by their item's key. */
  private readonly pendingEntries = new Map<string, PendingEntry>();
  private readonly pendingCollections = new Map<string, PendingCollection>();
  private nextKey = 0;
  /** Add sub-collection's Fill, kept while a new sub-collection of it is being made (step 28.16). */
  readonly stash = signal<FillStash | null>(null);

  /**
   * The current step's heading; it takes the focus on every step change (not when the dialog opens). The Check step's
   * own heading stays in the DOM while Preview shows, so it has its own reference.
   */
  private readonly stepHeading = viewChild<ElementRef<HTMLElement>>('stepHeading');
  private readonly checkHeading = viewChild<ElementRef<HTMLElement>>('checkHeading');
  private readonly manualHeading = viewChild<ElementRef<HTMLElement>>('manualHeading');
  /** The dialog's title: on the choice it is the step's question (step 28.17). */
  private readonly dialogTitle = viewChild<ElementRef<HTMLElement>>('dialogTitle');
  private readonly currentHeading = computed(() => {
    const step = this.step();
    if (step === 'check') return this.checkHeading();
    if (step === 'manual') return this.manualHeading();
    if (step === 'choice') return this.dialogTitle();
    return this.stepHeading();
  });
  /** Where the Preview came from (step 28.17: Add by hand goes on to it too); its Back returns there. */
  readonly previewFrom = signal<'check' | 'manual'>('check');
  /** The step the bar marks: Add by hand is step 3, in the place of Check. */
  protected readonly barStep = computed<AddStep>(() => (this.step() === 'manual' ? 'check' : this.step()));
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

  /** The entry steps show the step indicator, Add by hand too (step 28.17); not the choice or the collection steps. */
  protected readonly showSteps = computed(() => ENTRY_STEPS.includes(this.step()));
  /** The collection the wizard fills: the existing one's name, or the new one's. */
  readonly collectionName = computed(() => this.target()?.name ?? this.collectionForm()?.name ?? '');
  /** What decides what the collection can hold: the existing collection, or the new one's request properties. */
  private readonly flagItem = computed<unknown>(() => this.target() ?? this.collectionForm()?.extras ?? {});
  /**
   * The collections row of Check and Add by hand (step 28.11): every collection the session sees, in One entry and
   * Several entries; null (no row) in collection mode, where the entry goes into the collection being filled.
   */
  protected readonly entryCollections = computed(() => (this.mode() === 'collection' ? null : this.allCollections()));
  /** The Preview's Collections line: the names of the Check step's chosen collections ("None"); null without the row. */
  protected readonly previewCollections = computed(() =>
    this.entryCollections() === null
      ? null
      : collectionNames(this.allCollections(), this.checked()?.request.collectionIds ?? []),
  );
  /** The line under the dialog's title on the entry steps of a run. */
  protected readonly modeLine = computed(() => {
    if (!ENTRY_STEPS.includes(this.step())) return null;
    if (this.mode() === 'several') return 'Adding several entries';
    if (this.mode() === 'collection') return `Adding to ${this.collectionName()}`;
    return null;
  });
  /** The Fill step's heading. */
  protected readonly fillHeading = computed(() =>
    this.target() ? `Add to ${this.collectionName()}` : `Fill ${this.collectionName()}`,
  );
  /**
   * The dialog's pending entries that look like the title being checked (same type, one title contains the other):
   * the Title step's note "Already in this list" (step 28.16). Only after the check ran.
   */
  protected readonly pendingMatches = computed(() => {
    if (this.similar() === null) return [];
    const wanted = this.title().trim().toLowerCase();
    if (wanted === '') return [];
    const out: string[] = [];
    for (const pending of this.pendingEntries.values()) {
      const title = (pending.request.title ?? '').trim();
      const other = title.toLowerCase();
      if (pending.request.type !== this.type() || other === '' || !(other.includes(wanted) || wanted.includes(other))) continue;
      out.push(`${title} (${detailOfRequest(pending.request)})`);
    }
    return out;
  });
  /** The Title step's note or warnings show, so Next reads "This is a new entry". */
  protected readonly titleWarned = computed(() => (this.similar()?.length ?? 0) > 0 || this.pendingMatches().length > 0);

  /** Entries in the collection or chosen for it: no checkbox, "Already in" on the duplicate note. */
  protected readonly fillAlreadyIn = computed(() => {
    const chosen = this.chosen()
      .filter((i) => i.kind === 'entry')
      .map((i) => i.id);
    return [...(this.targetDetail()?.entryIds ?? []), ...chosen];
  });
  /** The collections Add collections offers: of the collection's flag only (the full build). */
  protected readonly fillCollections = computed(() =>
    fittingCollections(this.allCollections(), { kind: 'collection', item: this.flagItem() }),
  );
  /** Never offered: itself and its (would-be) parents' ancestors, so no loop can be asked for. */
  protected readonly fillExclude = computed(() => {
    const all = this.allCollections();
    const target = this.target();
    const parents = target ? [target.id] : (this.collectionForm()?.parentIds ?? (this.parent() ? [this.parent()!.id] : []));
    const out = new Set(parents);
    for (const id of parents) for (const a of ancestorIds(all, id)) out.add(a);
    return [...out];
  });
  /** Collections already in or chosen. */
  protected readonly fillTaken = computed(() => [
    ...(this.targetDetail()?.children.map((c) => c.id) ?? []),
    ...this.chosen()
      .filter((i) => i.kind === 'collection')
      .map((i) => i.id),
  ]);
  /** Collection mode: the duplicate note's action per match. */
  protected readonly matchAction = computed(() =>
    this.mode() === 'collection' ? `Add it to ${this.collectionName()}` : null,
  );
  protected readonly alreadyText = computed(() =>
    this.target() ? `Already in ${this.collectionName()}` : `Already chosen for ${this.collectionName()}`,
  );

  constructor() {
    // Escape and a click beside the dialog go where the close button goes (step 28.16)
    closeGuard(this.dialogRef, () => this.requestClose());
    afterRenderEffect(() => {
      const heading = this.currentHeading()?.nativeElement ?? null;
      if (heading && heading !== this.lastHeading) {
        // The first heading is the one the dialog opens with; the dialog puts the focus into its first field then.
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
    this.fillQueries
      .pipe(
        switchMap((q) => {
          if (q === '') return of(null);
          this.fillSearching.set(true);
          return this.searchService
            .search({
              filter: { field: 'title', cmp: 'CONTAINS', value: q },
              sort: [{ field: 'title', dir: 'ASC' }],
              page: 0,
              size: FILL_RESULTS,
            })
            .pipe(
              map((page) => page.items),
              catchError((err: unknown) => {
                this.fillError.set(failureMessage(err, 'Could not search your library.'));
                return of([] as Entry[]);
              }),
            );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((items) => {
        this.fillSearching.set(false);
        this.fillResults.set(items === null ? null : fittingEntries(items, this.flagItem()));
      });
  }

  ngOnInit(): void {
    this.fieldService.load().subscribe({ error: () => undefined });
    // the collections row of the entry steps (step 28.11) and the collection steps need them; Fill reads its own
    if (this.step() === 'fill') this.refreshTarget();
    else this.loadCollections();
    // step 33: a TMDB title picked outside the dialog (the Similar overlay) goes the way of a picked search result:
    // its data and the TMDB id check, then Check (a failure shows the TMDB step's error note with Try again)
    const picked = this.data.start === 'tmdb' ? this.data.tmdb : null;
    if (picked) this.loadPreview({ tmdbId: picked.tmdbId, type: picked.type, title: picked.title ?? '' });
  }

  // --- the choice ---------------------------------------------------------------------------------------------------

  chooseOne(): void {
    this.mode.set('one');
    this.goTo('title');
  }

  chooseSeveral(): void {
    this.mode.set('several');
    this.goTo('title');
  }

  chooseCollection(): void {
    this.mode.set('collection');
    this.loadCollections();
    this.goTo('collection');
  }

  /** Back on the Title step of One entry and Several entries (before the first one is made). */
  backToChoice(): void {
    this.similar.set(null);
    this.goTo('choice');
  }

  // --- the entry steps ----------------------------------------------------------------------------------------------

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
    if (this.titleWarned()) {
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
        if (!this.titleWarned()) {
          this.searchTmdb();
        }
      },
      error: () => {
        // the check is only a warning; go on without it (the dialog's own pending entries still count)
        this.loading.set(false);
        this.similar.set([]);
        if (!this.titleWarned()) this.searchTmdb();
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
   * Add by hand's Cancel: One entry closes the dialog (as before); Several entries goes back to the Title step and
   * collection mode back to Fill (what was made stays).
   */
  cancelManual(): void {
    if (this.mode() === 'one') this.back();
    else if (this.mode() === 'several') this.backToTitle();
    else this.backToFill();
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
    this.previewFrom.set('check');
    this.checked.set(result);
    this.errors.set({});
    this.goTo('preview');
  }

  /**
   * Add by hand's Next (step 28.17): the form's request goes to the Preview like Check's, with a card made from it;
   * the form stays as it is for Back.
   */
  manualToPreview(request: EntryRequest, start: StartProgress | null, shorts?: string[]): void {
    this.previewFrom.set('manual');
    this.checked.set({ request, start, card: manualCard(request, start), ...(shorts ? { shorts } : {}) });
    this.errors.set({});
    this.goTo('preview');
  }

  /** Preview's Back: the Check step or Add by hand again, with everything as it was. */
  backToCheck(): void {
    this.goTo(this.previewFrom());
  }

  /** Preview's Create: posts exactly the Check step's request, then starts the watchthrough for Watching. */
  createChecked(): void {
    const result = this.checked();
    if (result) {
      this.create(result.request, result.start, result.shorts);
    }
  }

  /**
   * Creates the entry (Preview or Add by hand). With `start` (Watching, a series: decision U7) the request carries the
   * status Watchlist and the watchthrough is started afterwards on the user's local day (review R37) at the given
   * season and episode, which sets the status to Watched. If that start fails, the entry stays on the watchlist and
   * opens with the note; nothing is deleted or retried. A failed create keeps the dialog open with its errors. In
   * Several entries and collection mode (step 28.10) the entry is not opened: it joins the run (below); Fill for an
   * existing collection creates it into that collection (`collectionIds`). The links of the Shorts row are added to the
   * created entry before anything else.
   */
  create(request: EntryRequest, start: StartProgress | null = null, shorts: string[] = []): void {
    if (this.busy()) {
      return;
    }
    if (this.mode() !== 'one') {
      // step 28.16: nothing is created before Done / Create collection
      this.addPending(request, start, shorts);
      return;
    }
    this.busy.set(true);
    this.errors.set({});
    // Created as Watched (with its Last watched log) or started as Watching, the entry becomes eligible for the
    // ranking (step 23.8): the status is read first, while it still describes only the other entries (spec 14.2); a
    // failed read only means 1 round.
    const eligible = !!request.lastWatchedOn || start !== null;
    const before: Observable<RankingStatus | null> = eligible ? this.ranking.status().pipe(catchError(() => of(null))) : of(null);
    before
      .pipe(
        switchMap((status) => this.entries.create(request).pipe(map((e) => ({ e, status })))),
        switchMap((made) => this.addShorts(made.e.id, request, shorts).pipe(map(() => made))),
      )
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
          this.errors.set(refusedCollections(errorsOf(err), request.collectionIds ?? [], this.allCollections()));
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

  /**
   * Adds a created entry's shorts. Never fails: the entry is made, so a refusal or a lost connection only shows a
   * message (it stays until dismissed, also after the dialog closed) naming every entry it happened to.
   */
  private addShorts(entryId: string, request: EntryRequest, links: string[]): Observable<unknown> {
    if (links.length === 0) return of(null);
    return this.shortService.add(entryId, links).pipe(
      catchError((err: unknown) => {
        this.shortsFailed.push((request.title ?? '').trim() || 'the new entry');
        const errors = fieldErrorsOf(err);
        const cause = (errors && Object.values(errors)[0]) || (causeOf(err) ?? 'the server gave no reason');
        this.snackBar.open(shortsFailedMessage(this.shortsFailed, cause), 'OK', { politeness: 'assertive' });
        return of(null);
      }),
    );
  }

  /** Looks a short's title up once; again only when the last try found none. */
  lookupShort(video: string): void {
    const known = this.shortTitles()[video];
    if (known && known.state !== 'missing') return;
    const set = (title: ShortTitle) => this.shortTitles.update((all) => ({ ...all, [video]: title }));
    set({ state: 'loading' });
    this.shortService.lookup(video).subscribe({
      next: (found) => set(found.title ? { state: 'found', title: found.title } : { state: 'missing' }),
      error: () => set({ state: 'missing' }),
    });
  }

  /** Plays a short of the Shorts row over the dialog, to check that it works; nothing is saved. */
  previewShort(short: ShortPreviewRequest): void {
    this.dialog.open(ShortsPreviewComponent, shortsPreviewConfig(short));
  }

  searchLabels(search: LabelSearch): void {
    this.labels.search(search.kind, search.query);
  }

  /** Plays a trailer key in the overlay (step 16): TMDB's, or a link as typed; nothing is saved. */
  playTrailer(key: string, title?: string): void {
    this.trailers.open(key, title);
  }

  /**
   * Cancel and the close button: the dialog closes with what the wizard did (`outcome()`: nothing for One entry, the
   * run's entries for Several entries, ...); without a dialog the page goes to the library.
   */
  back(): void {
    this.requestClose();
  }

  /**
   * Every way out of the dialog but Done and Create (the close button, Cancel, Escape, a click beside it; step 28.16):
   * closes at once when nothing would be lost, else asks first ("Closing dialogs").
   */
  requestClose(): void {
    const question = this.closeQuestion();
    if (!question) {
      this.finish();
      return;
    }
    askConfirm(this.dialog, question).subscribe((answer) => {
      if (answer === 'discard') this.finish();
      else if (answer === 'create') void this.createFromQuestion();
    });
  }

  /** "Create them" (step 28.16): what Done or Create collection would do; inside a new sub-collection, the outer Done. */
  private async createFromQuestion(): Promise<void> {
    if (this.stash()) this.unstash(null);
    if (this.mode() === 'collection' && !this.target()) await this.fillCreate();
    else await this.done();
  }

  /**
   * Step 28.16: what the dialog still has to create, as "Close without creating them?" with Create them, Discard and
   * Keep adding; null when nothing is pending. A new collection asks as soon as it has a member.
   */
  private pendingQuestion(): ConfirmDialogData | null {
    const outer = this.stash()?.chosen ?? [];
    let message: string;
    let items: string[];
    if (this.mode() === 'several') {
      items = this.added()
        .filter((r) => !r.created)
        .map((r) => r.title);
      message = 'Closing now does not create these entries:';
    } else if (this.target() || this.stash()) {
      const target = this.target() ?? this.stash()!.target;
      items = [...(this.stash() ? outer : this.chosen())].filter((i) => !i.done).map((i) => (i.isNew ? `${i.name} (new)` : i.name));
      message = `Closing now adds nothing of this to ${target.name}:`;
    } else {
      const name = this.collectionForm()?.name;
      if (!name || this.chosen().length === 0) return null;
      items = this.chosen()
        .filter((i) => i.isNew)
        .map((i) => i.name);
      message = items.length
        ? `Closing now does not create the collection "${name}" or these new entries:`
        : `Closing now does not create the collection "${name}".`;
      return pendingAnswers(message, items, true);
    }
    return items.length ? pendingAnswers(message, items, false) : null;
  }

  /** What closing now would lose, as the question to ask; null when nothing would be lost. */
  private closeQuestion(): ConfirmDialogData | null {
    const pending = this.pendingQuestion();
    if (pending) return pending;
    const step = this.step();
    const newCollection = this.mode() === 'collection' && !this.target();
    const draft = this.collectionDraft();
    const collectionStarted =
      newCollection && (this.collectionForm() !== null || !!draft?.name || !!draft?.description || this.chosen().length > 0);
    const entryStarted =
      (step === 'title' && this.title().trim() !== '') || ['search', 'check', 'preview', 'manual'].includes(step);
    if (collectionStarted) {
      const name = this.collectionForm()?.name || draft?.name;
      return discardQuestion('Discard this collection?', name ? `${name} is not created yet.` : 'The collection is not created yet.');
    }
    if (entryStarted) return discardQuestion('Discard this entry?', 'It is not added yet.');
    return null;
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

  // --- several entries and collection mode: a run (step 28.10) -----------------------------------------------------

  /** The ranking status of a run: read once, before its first eligible create (a failed read means 1 round). */
  private runRankingStatus(): Observable<RankingStatus | null> {
    if (this.rankingBefore !== undefined) return of(this.rankingBefore);
    return this.ranking.status().pipe(
      catchError(() => of(null)),
      tap((status) => (this.rankingBefore = status)),
    );
  }

  /**
   * A run's Create (step 28.16): the entry waits in the dialog. Several entries: a row of Added so far, back to an
   * emptied Title step. Collection mode: a new member of Fill (an entry the new collection can't hold, the full build,
   * is not kept: Fill says why).
   */
  private addPending(request: EntryRequest, start: StartProgress | null, shorts: string[]): void {
    const key = `new-${++this.nextKey}`;
    const title = (request.title ?? '').trim();
    const detail = detailOfRequest(request);
    this.resetEntrySteps();
    if (this.mode() === 'several') {
      this.pendingEntries.set(key, { request, start, shorts });
      const collections = collectionNames(this.allCollections(), request.collectionIds ?? []);
      this.added.update((list) => [{ key, title, detail, collections }, ...list]);
      this.goTo('title');
      return;
    }
    this.fillError.set(null);
    const problem = this.target() ? null : entryProblem(request, this.flagItem());
    if (problem) {
      this.fillError.set(`${title} ${problem}.`);
    } else {
      this.pendingEntries.set(key, { request, start, shorts });
      this.chosen.update((list) => [{ kind: 'entry', id: key, name: title, detail, isNew: true }, ...list]);
    }
    this.goTo('fill');
  }

  /** The pills of a row (step 28.16): one or two names in full; from three the first two and "+n more". */
  protected pills(names: readonly string[]): string[] {
    return names.length <= 2 ? [...names] : [names[0], names[1], `+${names.length - 2} more`];
  }

  /** × on a row of Added so far: the entry is not created. */
  removeAdded(row: AddedEntry): void {
    if (this.busy()) return;
    this.pendingEntries.delete(row.key);
    this.added.update((list) => list.filter((r) => r.key !== row.key));
  }

  /**
   * Creates one pending entry (with `collectionIds` when given): the ranking status first when it will be eligible
   * (read once per dialog), then the create, its shorts, then a Watching series' watchthrough. Never throws: a refused create is
   * its error as one line; a failed start is the U7 note on a created entry.
   */
  private async createPending(pending: PendingEntry, collectionIds: string[] | null): Promise<CreateOutcome> {
    const request: EntryRequest = collectionIds ? { ...pending.request, collectionIds } : pending.request;
    if (request.lastWatchedOn || pending.start) await firstValueFrom(this.runRankingStatus());
    let entry: Entry;
    try {
      entry = await firstValueFrom(this.entries.create(request));
    } catch (err: unknown) {
      return { error: this.createErrorText(err, request) };
    }
    if (pending.shorts.length) await firstValueFrom(this.addShorts(entry.id, request, pending.shorts));
    if (!pending.start) {
      if (isRankable(entry)) this.rankingEntries.push(entry.id);
      return { entry };
    }
    try {
      await firstValueFrom(this.watch.start(entry.id, { startedOn: localDate(), ...pending.start }));
      this.rankingEntries.push(entry.id);
      return { entry };
    } catch (err: unknown) {
      return { entry, note: startFailedNote(startFailureCause(err), START_ON_PAGE) };
    }
  }

  /** A refused create in words: the fields by their labels, a refused collection by its name. */
  private createErrorText(err: unknown, request: EntryRequest): string {
    const errors = refusedCollections(errorsOf(err), request.collectionIds ?? [], this.allCollections());
    const lines = [
      ...readableErrors(withoutCollectionErrors(errors), (key) => this.fieldService.field(key)?.label),
      ...Object.entries(errors)
        .filter(([key]) => isCollectionsKey(key))
        .map(([, message]) => message),
    ];
    return lines.join(' ') || 'The entry could not be created.';
  }

  private entryItem(id: string, name: string, detail: string, made = false, note?: string): FillItem {
    return { kind: 'entry', id, name, detail, ...(made ? { made } : {}), ...(note ? { note } : {}) };
  }

  /** The entry steps start again: the Title step emptied, the Movie / Series choice and the dismissed warnings kept. */
  private resetEntrySteps(): void {
    this.title.set('');
    this.similar.set(null);
    this.results.set(null);
    this.tmdbError.set(null);
    this.pickedId.set(null);
    this.failedPick = null;
    this.sameTmdbId.set([]);
    this.preview.set(null);
    this.checked.set(null);
    this.errors.set({});
  }

  // --- the New collection step ------------------------------------------------------------------------------------

  /** The session's collections, once (the form's parents, the Fill step's pickers). */
  private loadCollections(): void {
    if (this.collectionsLoaded) return;
    this.collectionsLoaded = true;
    this.collectionService.list().subscribe({
      next: (list) => this.allCollections.set(list),
      error: () => (this.collectionsLoaded = false),
    });
  }

  /** Next: the values are kept (nothing is created yet) and Fill follows. */
  collectionNext(value: CollectionFormValue): void {
    this.collectionForm.set(value);
    this.formErrors.set({});
    this.fillError.set(null);
    // what was chosen must still fit the (maybe changed) flag
    const fits = new Set(this.fillCollections().map((c) => c.id));
    this.chosen.update((list) => list.filter((i) => i.kind === 'entry' || fits.has(i.id)));
    this.goTo('fill');
  }

  /**
   * The New collection step's Back: to the choice, to Add sub-collection's Fill (a new sub-collection, step 28.16), or,
   * when the wizard started there, Cancel.
   */
  collectionBack(): void {
    if (this.stash()) this.unstash(null);
    else if (this.startedAtCollection) this.back();
    else this.goTo('choice');
  }

  /** Add sub-collection's New sub-collection: the New collection step inside this collection; Fill is kept. */
  fillNewCollection(): void {
    const target = this.target();
    if (!target || this.stash()) return;
    this.stash.set({ target, detail: this.targetDetail(), chosen: this.chosen() });
    this.target.set(null);
    this.targetDetail.set(null);
    this.chosen.set([]);
    this.collectionForm.set(null);
    this.collectionDraft.set(null);
    this.formErrors.set({});
    this.fillError.set(null);
    this.fillResults.set(null);
    this.goTo('collection');
  }

  /** Back to Add sub-collection's Fill, with the new sub-collection as a pending member (or without, on Back). */
  private unstash(made: FillItem | null): void {
    const stash = this.stash();
    if (!stash) return;
    this.stash.set(null);
    this.target.set(stash.target);
    this.targetDetail.set(stash.detail);
    this.chosen.set(made ? [made, ...stash.chosen] : stash.chosen);
    this.collectionForm.set(null);
    this.collectionDraft.set(null);
    this.fillResults.set(null);
    this.goTo('fill');
  }

  // --- the Fill step ------------------------------------------------------------------------------------------------

  /** Fill for a new collection: Back to its values. */
  fillBack(): void {
    this.goTo('collection');
  }

  /** Back to Fill (the Title step's "Back to Phase 1"). */
  backToFill(): void {
    this.similar.set(null);
    this.goTo('fill');
  }

  /** Add a new entry: the entry steps in collection mode, from an empty Title step. */
  fillNewEntry(): void {
    this.resetEntrySteps();
    this.fillResults.set(null);
    this.goTo('title');
  }

  fillSearch(text: string): void {
    this.fillError.set(null);
    this.fillQueries.next(text.trim());
  }

  /** Entries ticked in the library search: chosen (step 28.16: also for an existing collection, added on Done). */
  fillChoose(list: Entry[]): void {
    const items = list.map((e) => this.entryItem(e.id, e.title, entryDetail(e)));
    this.chosen.update((chosen) => [...items, ...chosen]);
  }

  /** A collection picked: chosen (added on Done for an existing collection). */
  fillPickCollection(collection: Collection): void {
    const item: FillItem = { kind: 'collection', id: collection.id, name: collection.name, detail: membersText(collection) };
    this.chosen.update((chosen) => [item, ...chosen]);
  }

  /** The duplicate note's "Add it to Phase 1": the existing entry is chosen; then Fill again. */
  addExisting(match: SimilarEntry): void {
    const item = this.entryItem(match.id, match.title, typeYearText(match.type, match.year));
    this.resetEntrySteps();
    this.goTo('fill');
    this.chosen.update((chosen) => [item, ...chosen.filter((i) => !(i.kind === 'entry' && i.id === item.id))]);
  }

  /** The matches the collection can hold (the full build leaves a hidden one out for a normal collection). */
  protected offeredMatches(matches: readonly SimilarEntry[]): string[] {
    return matches.filter((m) => entryProblem(m, this.flagItem()) === null).map((m) => m.id);
  }

  /**
   * × on a chosen member (step 28.16): left out, nothing is called; a new entry or sub-collection is then not created
   * (one already made by an earlier, partly failed Create collection stays in the library).
   */
  fillLeaveOut(item: FillItem): void {
    if (this.busy()) return;
    if (item.isNew) {
      this.pendingEntries.delete(item.id);
      this.pendingCollections.delete(item.id);
    }
    this.chosen.update((chosen) => chosen.filter((i) => !(i.kind === item.kind && i.id === item.id)));
  }

  /**
   * Create collection (step 28.16): the new entries first, in order (each into the library), then one
   * `POST /api/collections` with the values and every member, so the collection has its members when it is created.
   * A new entry that fails stays with its error and the collection waits (the entries made stay chosen as existing
   * ones, so the next Create collection only makes what is missing). A 400 of the collection goes back to the step it
   * belongs to: the form's fields to the New collection step, the members' to Fill. Inside Add sub-collection the new
   * collection is not created here: it goes back to that Fill as a pending member, created on its Done.
   */
  async fillCreate(): Promise<void> {
    const form = this.collectionForm();
    if (!form || this.busy() || this.chosen().length === 0) return;
    if (this.stash()) {
      const key = `new-${++this.nextKey}`;
      const members = [...this.chosen()].reverse();
      this.pendingCollections.set(key, { form, members });
      this.unstash({ kind: 'collection', id: key, name: form.name, detail: `${members.length} ${members.length === 1 ? 'member' : 'members'}`, isNew: true });
      return;
    }
    this.busy.set(true);
    this.fillError.set(null);
    // only new entries make it wait: without any, the collection is posted at once
    if (this.chosen().some((i) => i.isNew) && !(await this.createNewEntries(null))) {
      this.busy.set(false);
      this.fillError.set('Some new entries could not be created; the collection waits for them. Leave them out or try again.');
      return;
    }
    const members = [...this.chosen()].reverse(); // oldest first
    const entries = members.filter((i) => i.kind === 'entry');
    const children = members.filter((i) => i.kind === 'collection');
    const request: CollectionCreateRequest = {
      ...form.extras,
      name: form.name,
      ...(form.description ? { description: form.description } : {}),
      ...(form.parentIds.length ? { parentIds: form.parentIds } : {}),
      ...(entries.length ? { entryIds: entries.map((i) => i.id) } : {}),
      ...(children.length ? { childIds: children.map((i) => i.id) } : {}),
    };
    this.collectionService.create(request).subscribe({
      next: (created) => {
        this.busy.set(false);
        this.createdCollection = created;
        this.finish();
      },
      error: (err: unknown) => {
        this.busy.set(false);
        const fields = fieldErrorsOf(err);
        if (!fields) {
          this.fillError.set(failureMessage(err, 'The collection could not be created.'));
          return;
        }
        const fillKeys = (key: string) =>
          key === 'members' || key.startsWith('entryIds') || key.startsWith('childIds') || key === 'request';
        const formErrors = Object.fromEntries(Object.entries(fields).filter(([key]) => !fillKeys(key)));
        if (Object.keys(formErrors).length > 0) {
          this.formErrors.set(formErrors);
          this.goTo('collection');
          return;
        }
        this.fillError.set(
          Object.entries(fields)
            .map(([key, message]) => {
              const entry = /^entryIds\[(\d+)\]$/.exec(key);
              const child = /^childIds\[(\d+)\]$/.exec(key);
              const named = entry ? entries[+entry[1]] : child ? children[+child[1]] : undefined;
              return named ? `${named.name} ${message}.` : readableErrors({ [key]: message })[0];
            })
            .join(' '),
        );
      },
    });
  }

  /**
   * Creates Fill's new entries, oldest first (`collectionIds` for an existing collection): each one made becomes an
   * existing member (a new collection) or leaves the list (an existing collection, which the create put it in), one
   * that fails keeps its error. True when none failed.
   */
  private async createNewEntries(collectionIds: string[] | null): Promise<boolean> {
    let ok = true;
    for (const item of [...this.chosen()].reverse()) {
      const pending = item.kind === 'entry' && item.isNew ? this.pendingEntries.get(item.id) : undefined;
      if (!pending) continue;
      const outcome = await this.createPending(pending, collectionIds);
      if ('error' in outcome) {
        ok = false;
        this.replaceChosen(item, { ...item, error: outcome.error });
        continue;
      }
      this.pendingEntries.delete(item.id);
      if (collectionIds) {
        this.changed = true;
        this.replaceChosen(item, outcome.note ? { ...item, id: outcome.entry.id, isNew: false, done: true, note: outcome.note } : null);
      } else {
        this.made++;
        const { error: _error, ...rest } = item;
        this.replaceChosen(item, { ...rest, id: outcome.entry.id, isNew: false, made: true, ...(outcome.note ? { note: outcome.note } : {}) });
      }
    }
    return ok;
  }

  /** Replaces (or, with null, drops) one chosen item. */
  private replaceChosen(item: FillItem, next: FillItem | null): void {
    this.chosen.update((list) =>
      list.flatMap((i) => (i.kind === item.kind && i.id === item.id ? (next ? [next] : []) : [i])),
    );
  }

  /**
   * Done (step 28.16): Several entries creates its pending entries, oldest first; Fill for an existing collection
   * creates and adds what is pending (below). With nothing left to do the dialog closes with what was made; otherwise
   * it stays open with what failed (and a series whose watchthrough could not start, with its note).
   */
  async done(): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    const settled = this.target() ? await this.commitFill() : await this.commitSeveral();
    this.busy.set(false);
    if (settled) this.finish();
  }

  /** Several entries' Done: creates every pending row; true when nothing is left to show. */
  private async commitSeveral(): Promise<boolean> {
    const shownBefore = this.added().some((r) => r.note);
    for (const row of [...this.added()].reverse()) {
      const pending = this.pendingEntries.get(row.key);
      if (!pending) continue;
      const outcome = await this.createPending(pending, null);
      if ('error' in outcome) {
        this.added.update((list) => list.map((r) => (r.key === row.key ? { ...r, error: outcome.error } : r)));
        continue;
      }
      this.pendingEntries.delete(row.key);
      this.changed = true;
      this.added.update((list) =>
        outcome.note
          ? list.map((r) => (r.key === row.key ? { ...r, key: outcome.entry.id, created: true, note: outcome.note, error: undefined } : r))
          : list.filter((r) => r.key !== row.key),
      );
    }
    const left = this.added();
    // a failed watchthrough start is shown once; the next Done closes
    return left.every((r) => r.created) && (shownBefore || left.length === 0);
  }

  /**
   * Fill for an existing collection's Done: its new entries (created into it), the chosen library entries (one bulk
   * add), the picked collections (a child link each), the new sub-collections (their new entries, then the collection
   * with this one as its parent). Whatever worked leaves the list; true when nothing is left.
   */
  private async commitFill(): Promise<boolean> {
    const target = this.target();
    if (!target) return true;
    this.fillError.set(null);
    const shownBefore = this.chosen().filter((i) => i.done).length;
    await this.createNewEntries([target.id]);
    const library = [...this.chosen()].reverse().filter((i) => i.kind === 'entry' && !i.isNew && !i.done);
    if (library.length > 0) {
      try {
        await firstValueFrom(this.collectionService.addEntries(target.id, library.map((i) => i.id)));
        this.changed = true;
        for (const item of library) this.replaceChosen(item, null);
      } catch (err: unknown) {
        const fields = fieldErrorsOf(err);
        for (const [index, item] of library.entries()) {
          const own = fields?.[`entryIds[${index}]`];
          const error = own ? `${item.name} ${own}.` : fields ? 'Not added: another entry was refused.' : failureMessage(err, 'Could not add it.');
          this.replaceChosen(item, { ...item, error });
        }
      }
    }
    for (const item of [...this.chosen()].reverse()) {
      if (item.kind !== 'collection' || item.isNew) continue;
      try {
        await firstValueFrom(this.collectionService.addChild(target.id, item.id));
        this.changed = true;
        this.replaceChosen(item, null);
      } catch (err: unknown) {
        const fields = fieldErrorsOf(err);
        this.replaceChosen(item, {
          ...item,
          error: fields ? Object.values(fields).map((m) => `${item.name} ${m}.`).join(' ') : failureMessage(err, `Could not add ${item.name}.`),
        });
      }
    }
    for (const item of [...this.chosen()].reverse()) {
      const pending = item.kind === 'collection' && item.isNew ? this.pendingCollections.get(item.id) : undefined;
      if (pending) await this.createSubCollection(target, item, pending);
    }
    const left = this.chosen();
    if (left.length > 0) this.refreshTarget();
    // a failed watchthrough start is shown once; the next Done closes
    return left.every((i) => i.done) && (left.length === 0 || shownBefore === left.length);
  }

  /** A new sub-collection on Done: its new entries first, then the collection inside `parent` with all its members. */
  private async createSubCollection(parent: Collection, item: FillItem, pending: PendingCollection): Promise<void> {
    const members: FillItem[] = [];
    for (const member of pending.members) {
      const newEntry = member.kind === 'entry' && member.isNew ? this.pendingEntries.get(member.id) : undefined;
      if (!newEntry) {
        members.push(member);
        continue;
      }
      const outcome = await this.createPending(newEntry, null);
      if ('error' in outcome) {
        this.replaceChosen(item, { ...item, error: `${member.name}: ${outcome.error}` });
        return;
      }
      this.pendingEntries.delete(member.id);
      this.changed = true;
      const made: FillItem = { ...member, id: outcome.entry.id, isNew: false, made: true };
      pending.members = pending.members.map((m) => (m === member ? made : m));
      members.push(made);
    }
    const entryIds = members.filter((m) => m.kind === 'entry').map((m) => m.id);
    const childIds = members.filter((m) => m.kind === 'collection').map((m) => m.id);
    const request: CollectionCreateRequest = {
      ...pending.form.extras,
      name: pending.form.name,
      ...(pending.form.description ? { description: pending.form.description } : {}),
      parentIds: [parent.id],
      ...(entryIds.length ? { entryIds } : {}),
      ...(childIds.length ? { childIds } : {}),
    };
    try {
      await firstValueFrom(this.collectionService.create(request));
      this.changed = true;
      this.pendingCollections.delete(item.id);
      this.replaceChosen(item, null);
    } catch (err: unknown) {
      const fields = fieldErrorsOf(err);
      const error = fields
        ? Object.values(fields).map((m) => `${pending.form.name}: ${m}.`).join(' ')
        : failureMessage(err, `${pending.form.name} could not be created.`);
      this.replaceChosen(item, { ...item, error });
    }
  }

  /** Reads the existing collection (its entries and children) and the flat list again (counts for the confirmation). */
  private refreshTarget(): void {
    const target = this.target();
    if (!target) return;
    this.collectionsLoaded = true;
    forkJoin({ list: this.collectionService.list(), detail: this.collectionService.get(target.id) }).subscribe({
      next: ({ list, detail }) => {
        this.allCollections.set(list);
        this.targetDetail.set(detail);
        this.target.set(detail.collection);
      },
      error: () => undefined,
    });
  }

  // --- closing ------------------------------------------------------------------------------------------------------

  /**
   * What the dialog hands its opener, however it is closed (Done, Cancel, ×, Escape, a click beside it): the run's
   * eligible entries for one ranking overlay, the new collection, the new entries of a collection that was not
   * created (a partly failed Create collection), whether anything was saved. Nothing when nothing happened.
   */
  outcome(): AddResult | undefined {
    const result: AddResult = {};
    if (this.rankingEntries.length > 0) {
      result.rankingRun = { entryIds: [...this.rankingEntries], before: this.rankingBefore ?? null };
    }
    if (this.createdCollection) {
      result.collection = { id: this.createdCollection.id, name: this.createdCollection.name };
    } else if (this.made > 0) {
      result.strayEntries = this.made;
    }
    if (this.changed) result.changed = true;
    return Object.keys(result).length > 0 ? result : undefined;
  }

  private finish(): void {
    const result = this.outcome();
    if (this.dialogRef) {
      if (result) this.dialogRef.close(result);
      else this.dialogRef.close();
    } else if (result?.collection) {
      void this.router.navigate(['/collections', result.collection.id]);
    } else {
      void this.router.navigateByUrl('/');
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

/** The Preview's card of an entry made by hand (step 28.17): what the request says, as far as the card shows it. */
function manualCard(request: EntryRequest, start: StartProgress | null): EntryCard {
  const release = request.releaseDate ?? undefined;
  const year = release ? Number(release.slice(0, 4)) : NaN;
  return {
    type: request.type ?? 'MOVIE',
    title: (request.title ?? '').trim(),
    year: Number.isFinite(year) ? year : undefined,
    pill: start ? 'watching' : request.status === 'WATCHED' ? 'watched' : 'watchlist',
    lastWatched: request.lastWatchedOn ? fullDate(request.lastWatchedOn) : undefined,
    releaseDate: release ? fullDate(release) : undefined,
    runtime: request.runtimeMinutes ? `${request.runtimeMinutes} min` : undefined,
    trailer: request.trailer ?? undefined,
    castCount: 0,
    genres: request.genres ?? [],
    studios: request.studios ?? undefined,
    networks: request.type === 'SERIES' ? (request.networks ?? undefined) : undefined,
    posterPath: request.posterPath ?? undefined,
  };
}

/** "Movie · 2011": a request's type and year. */
function detailOfRequest(request: EntryRequest): string {
  return typeYearText(request.type ?? 'MOVIE', request.releaseDate?.slice(0, 4));
}

/** "Close without creating them?" with Create them (or Create collection), Discard and Keep adding (step 28.16). */
function pendingAnswers(message: string, items: string[], collection: boolean): ConfirmDialogData {
  return {
    title: 'Close without creating them?',
    message,
    items,
    answers: [
      { value: 'create', label: collection ? 'Create collection' : 'Create them', primary: true },
      { value: 'discard', label: 'Discard' },
      { value: 'keep', label: 'Keep adding' },
    ],
    safe: 'keep',
  };
}

/** "Discard this entry?": Discard closes, Keep editing (also Escape) goes back to the dialog. */
function discardQuestion(title: string, message: string): ConfirmDialogData {
  return {
    title,
    message,
    answers: [
      { value: 'discard', label: 'Discard' },
      { value: 'keep', label: 'Keep editing', primary: true },
    ],
    safe: 'keep',
  };
}

/** "The shorts of "Heat" could not be added (...)": what to tell when created entries are left without their shorts. */
export function shortsFailedMessage(titles: readonly string[], cause: string): string {
  const names = titles.map((t) => `"${t}"`).join(', ');
  return `The shorts of ${names} could not be added (${cause.replace(/\.\s*$/, '')}). Add them with + Short on the entry's page.`;
}

/** Why the start failed, in words: the field errors of a 400 as lines, else the status' cause. */
function startFailureCause(err: unknown): string {
  const fields = fieldErrorsOf(err);
  if (fields) {
    return readableErrors(fields).join(' ');
  }
  return causeOf(err) ?? 'the server gave no reason';
}
