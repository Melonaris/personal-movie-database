import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  OnInit,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MatDividerModule } from '@angular/material/divider';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule, MatMenuTrigger } from '@angular/material/menu';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, ParamMap, Router } from '@angular/router';
import { catchError, EMPTY, map, Observable, of, Subject, switchMap } from 'rxjs';
import { AdvancedPanelComponent } from '../../components/advanced-panel/advanced-panel.component';
import { LibraryItemComponent, LibraryMenuRequest } from '../../components/library-item/library-item.component';
import { LibrarySortComponent } from '../../components/library-sort/library-sort.component';
import { ListOptionsComponent, listOptionConditions, listOptionParams } from '../../components/list-options/list-options.component';
import { ProgressDialogComponent, ProgressDialogData } from '../../components/progress-dialog/progress-dialog.component';
import { SegmentedControlComponent, SegmentedOption } from '../../components/segmented-control/segmented-control.component';
import { LabelSearch } from '../../components/query-group/query-group.component';
import { Entry } from '../../models/entry.model';
import { EntryType } from '../../models/field.model';
import { Suggestion } from '../../models/label.model';
import { FilterCondition, FilterNode, QueryGroup, SavedSearch, SearchRequest } from '../../models/search.model';
import { ContinueWatchingItem, Watchthrough } from '../../models/watch.model';
import { FieldService } from '../../services/field.service';
import { LabelService } from '../../services/label.service';
import { PersonService } from '../../services/person.service';
import { RankingOverlayService } from '../../services/ranking-overlay.service';
import { RankingService } from '../../services/ranking.service';
import { EntryCollectionsService } from '../../services/entry-collections.service';
import { QuickActionsService, QuickResult, RunningWatch } from '../../services/quick-actions.service';
import { SavedSearchService } from '../../services/saved-search.service';
import { SearchService } from '../../services/search.service';
import { WatchService } from '../../services/watch.service';
import { failureMessage, readableErrors } from '../../utils/api-error';
import { errorsOf } from '../../utils/field-values';
import { labelSuggestions, latestSuggestions } from '../../utils/label-suggestions';
import {
  ADVANCED_PATH,
  DEFAULT_STATE,
  LibraryState,
  LibraryView,
  QUICK_FILTERS,
  QuickFilter,
  conditionCount,
  effectiveSort,
  fieldSortOf,
  libraryRequest,
  parseLibraryParams,
  VIEW_OPTIONS,
  sameRequest,
  sameFilter,
  sortKeyOf,
  sortOf,
  sortOffered,
  toLibraryParams,
  viewParam,
  watchingShown,
} from '../../utils/library-query';
import { Position, QuickAction, nextEpisode, nextSeason, quickActions } from '../../utils/quick-actions';
import { buildFilter, fromFilter, newGroup, splitSearchErrors } from '../../utils/search-query';
import { readView, writeView } from '../../utils/view-storage';
import { START_NOTE_STATE } from '../../utils/watch-format';
import type { AddDialogData, AddPage, AddResult } from '../../dialogs/add/add.page';
import { strayEntriesMessage } from '../../utils/collection-graph';

/** How long the title input and the advanced conditions wait after the last change before they filter the list. */
export const TYPING_DELAY_MS = 300;

/** Where the browser remembers the list / card choice (plan.md → Feature 9; the URL's `view` wins). */
export const VIEW_STORAGE_KEY = 'pmdb.library-view';

/** How long the message after a quick action (with Undo) stays: 15 s, long enough to tab to Undo. */
export const MESSAGE_MS = 15000;

/** Where the focus goes back to after the menu, the dialog or an action: an entry's ⋮ button or its link. */
interface FocusTarget {
  id: string;
  source: LibraryMenuRequest['source'];
}

/**
 * The library (plan.md → Feature 8): one page for browsing and searching. Its state lives in the URL's query
 * parameters (`utils/library-query`); every change navigates (typing replaces the history entry), and the page loads
 * what the URL says through the search endpoint. Quick filters, type, title text, the list options' conditions and the
 * Advanced panel's conditions are combined with AND.
 *
 * The entries' context menu (plan.md → Feature 15: right-click, long-press, the row's ⋮ button, the menu key) logs
 * watching quickly: the items per entry state (`utils/quick-actions`), the calls (`QuickActionsService`), the Update
 * progress dialog, a message with Undo, the reload, and the focus back on the ⋮ button or the entry.
 */
@Component({
  selector: 'app-list-page',
  imports: [
    MatButtonModule,
    MatDividerModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatPaginatorModule,
    MatSelectModule,
    AdvancedPanelComponent,
    LibraryItemComponent,
    LibrarySortComponent,
    ListOptionsComponent,
    SegmentedControlComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './list.page.html',
  styleUrl: './list.page.scss',
})
export class ListPage implements OnInit {
  private readonly searchService = inject(SearchService);
  private readonly watchService = inject(WatchService);
  private readonly fieldService = inject(FieldService);
  private readonly labelService = inject(LabelService);
  private readonly personService = inject(PersonService);
  private readonly savedSearchService = inject(SavedSearchService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly dialog = inject(MatDialog);
  private readonly ranking = inject(RankingService);
  private readonly rankingOverlay = inject(RankingOverlayService);

  /**
   * Whether "Rank entries" can start (step 23.8): at least 5 eligible entries the session can see; null until the
   * status is read (when the ⋯ menu opens) or when it could not be read (then the overlay itself finds out).
   */
  readonly canRank = signal<boolean | null>(null);
  protected readonly cannotRank = computed(() => this.canRank() === false);

  private readonly quick = inject(QuickActionsService);
  private readonly entryCollections = inject(EntryCollectionsService);
  private readonly snackBar = inject(MatSnackBar);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  /** The state the URL describes. */
  readonly state = signal<LibraryState>(DEFAULT_STATE);
  /** The quick filter's options: Watching only while series are among the types shown (it appears and disappears). */
  protected readonly quickFilters = computed<SegmentedOption<QuickFilter>[]>(() => {
    const watching = watchingShown(this.state().type);
    return QUICK_FILTERS.map((f) => (f.value === 'watching' ? { ...f, present: watching } : f));
  });
  /** The list / card switch (icon only). */
  protected readonly viewOptions: SegmentedOption<LibraryView>[] = VIEW_OPTIONS;
  /** The title input's text: ahead of the URL while the user types. */
  readonly text = signal('');
  /** The Advanced panel's query: ahead of the URL while the user edits it (incomplete conditions live only here). */
  readonly query = signal<QueryGroup>(newGroup('AND'));
  /** The list options' own URL parameters in effect (none in the normal build). */
  readonly optionParams = signal<Readonly<Record<string, string>>>({});
  /** The list options' extra conditions, from their URL parameters. */
  readonly options = computed<FilterCondition[]>(() => listOptionConditions(this.optionParams()));
  readonly entries = signal<Entry[]>([]);
  /** Entry id → the running watchthrough of a series being watched (from GET /api/continue-watching). */
  readonly progress = signal<ReadonlyMap<string, Watchthrough>>(new Map());
  /** The quick filter of the results shown (the state's runs ahead while a changed filter loads). */
  private readonly shownFilter = signal<QuickFilter>(DEFAULT_STATE.filter);
  /** A new results block (which fades in) for every quick filter and view the results are shown with. */
  protected readonly resultsKey = computed(() => `${this.shownFilter()}|${this.state().view}`);
  /** The results fade out while a changed quick filter loads. */
  protected readonly leaving = computed(() => this.loaded() && this.shownFilter() !== this.state().filter);
  readonly total = signal(0);
  readonly loaded = signal(false);
  readonly errors = signal<string[]>([]);
  readonly saved = signal<SavedSearch[]>([]);
  /** Condition id → the backend's rejection of that condition in the last search, shown under its row. */
  readonly conditionErrors = signal<Record<number, string>>({});
  protected readonly fields = this.fieldService.fields;
  /** The field list is here (or failed to load): the first request waits for it, to know which sorts exist. */
  private readonly ready = signal(false);

  private readonly labels = labelSuggestions(this.labelService.search.bind(this.labelService));
  /** Actor suggestions for the search-only `actor` field (step 13, decision D2); actors have an id and a name too. */
  private readonly actors = latestSuggestions(this.personService.search.bind(this.personService));
  /** Field key → suggestions, for the query builder. */
  readonly suggestions = computed<Record<string, Suggestion[]>>(() => ({
    tag: this.labels.tags(),
    genre: this.labels.genres(),
    // step 21
    studio: this.labels.studios(),
    network: this.labels.networks(),
    composer: this.labels.composers(),
    // step 20: one list of filmmakers for both fields
    director: this.labels.filmmakers(),
    creator: this.labels.filmmakers(),
    actor: this.actors.list(),
  }));

  /** The fields the sort can offer (the select adds the sort-only keys itself). */
  protected readonly sortableFields = computed(() => this.fieldService.fields().filter((f) => f.sortable));
  private readonly sortableKeys = computed(() => new Set(this.sortableFields().map((f) => f.key)));
  /** The fields the builder offers: the session's searchable fields from /api/fields. */
  protected readonly searchableFields = this.fieldService.searchable;
  /** The sort key in effect (`<field>.asc|desc`). */
  protected readonly sortKey = computed(() => effectiveSort(this.state(), this.sortableKeys()));
  /** Whether any criterion narrows the list (for the empty text). */
  protected readonly narrowed = computed(() => {
    const s = this.state();
    return s.q.trim() !== '' || s.filter !== 'all' || s.type !== null || s.adv !== null || this.options().length > 0;
  });
  /** The advanced filter of the query and the request position of each of its conditions. */
  private readonly built = computed(() => buildFilter(this.query(), this.fieldService.byKey(), ADVANCED_PATH));
  /** The number of complete advanced conditions in the URL ("Advanced · 2"). */
  protected readonly advancedCount = computed(() => conditionCount(this.state().adv));
  protected readonly advancedLabel = computed(() => {
    const n = this.advancedCount();
    return !this.state().panel && n > 0 ? `Advanced · ${n}` : 'Advanced';
  });

  /** The last title text this page wrote to (or took from) the URL, so typing is never overwritten by its own echo. */
  private committedQ = '';
  /** The same for the advanced filter, so editing the query is never overwritten by the URL's echo of an older edit. */
  private committedAdv: FilterNode | null = null;
  private savedLoaded = false;
  /** The first URL the page reads: the only one where a missing `view` means the remembered choice. */
  private firstUrl = true;
  /** The view the browser remembers (or null), so it is only written when it changes. */
  private rememberedView = readView(VIEW_STORAGE_KEY);
  /** The add dialog while it is open. */
  private addRef: MatDialogRef<AddPage, AddResult> | null = null;
  /** The add dialog while it is open (read-only, for the specs). */
  get addDialog(): MatDialogRef<AddPage, AddResult> | null {
    return this.addRef;
  }
  private opening = false;
  private destroyed = false;

  /** The entry the context menu is for, its items, and where it opens (viewport coordinates). */
  protected readonly menuEntry = signal<Entry | null>(null);
  protected readonly menuActions = signal<QuickAction[]>([]);
  protected readonly menuAt = signal({ x: 0, y: 0 });
  /** The menu's accessible name. */
  protected readonly menuLabel = computed(() => {
    const entry = this.menuEntry();
    return entry ? `Actions for ${entry.title}` : '';
  });
  protected readonly menuTrigger = viewChild.required<MatMenuTrigger>('menuAnchor');
  /** The menu is open (the ⋮ button's `aria-expanded`). */
  protected readonly menuIsOpen = signal(false);
  /** The running watchthrough of the menu's series (read when the menu opens), with its seasons. */
  private menuRunning: RunningWatch | null = null;
  /** Where the focus goes when the menu closes without an action. */
  private menuOrigin: FocusTarget | null = null;
  /** A menu item was picked: its action takes care of the focus. */
  private menuActed = false;
  /** Where the focus goes once the next load is shown. */
  private focusAfterLoad: FocusTarget | null = null;
  private progressRef: MatDialogRef<ProgressDialogComponent, Position> | null = null;
  private typingTimer: ReturnType<typeof setTimeout> | undefined;
  private advTimer: ReturnType<typeof setTimeout> | undefined;

  /**
   * Every reload goes through here, with the request positions of the advanced conditions; `switchMap` drops an older
   * request, so the last one always wins.
   */
  private readonly requests = new Subject<{ request: SearchRequest; paths: Map<string, number>; filter: QuickFilter }>();

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      clearTimeout(this.typingTimer);
      clearTimeout(this.advTimer);
      this.addRef?.close(); // leaving the library (also to the new entry) takes the dialog with it
      this.progressRef?.close();
    });
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((params) => this.applyUrl(params));
    // whoever opened the ranking overlay (the day's first visit, a new entry, "Rank entries"), the list shows the new scores once it
    // closes (ranking-spec 16.3)
    this.rankingOverlay.closed.pipe(takeUntilDestroyed()).subscribe(() => this.reload());
    this.requests
      .pipe(
        switchMap(({ request, paths, filter }) =>
          this.searchService.search(request).pipe(
            switchMap((p) => this.withProgress(p.items).pipe(map((progress) => ({ p, progress, filter })))),
            catchError((err: unknown) => {
              this.shownFilter.set(filter);
              this.showErrors(errorsOf(err, 'Could not load the list.'), paths);
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ p, progress, filter }) => {
        // a page past the last one (a bookmark, or entries deleted or filtered away since): go to the last page that
        // exists instead of an empty list next to a paginator that counts entries (review R68); the target is always a
        // lower page, so this ends at the first page at the latest
        if (p.items.length === 0 && p.total > 0 && p.page > 0 && p.size > 0) {
          this.go({ page: Math.ceil(p.total / p.size) - 1 }, true);
          return;
        }
        this.entries.set(p.items);
        this.progress.set(progress);
        this.shownFilter.set(filter);
        this.total.set(p.total);
        this.loaded.set(true);
        this.errors.set([]);
        this.conditionErrors.set({});
        const target = this.focusAfterLoad;
        this.focusAfterLoad = null;
        if (target) afterNextRender(() => this.focus(target), { injector: this.injector });
      });
    // Conditions that became complete (or were removed) filter the list after the same pause as the title.
    effect(() => {
      const filter = this.built().filter;
      if (!this.ready()) return;
      untracked(() => {
        if (sameFilter(filter, this.committedAdv)) {
          clearTimeout(this.advTimer);
          return;
        }
        clearTimeout(this.advTimer);
        this.advTimer = setTimeout(() => this.commitAdvanced(), TYPING_DELAY_MS);
      });
    });
  }

  ngOnInit(): void {
    const done = () => {
      this.ready.set(true);
      this.reload();
    };
    this.fieldService.load().subscribe({ next: done, error: done });
  }

  /**
   * Takes over a state from the URL (first load, a click, back / forward) and loads it. The view: a `view` in the URL
   * wins and is remembered; only the first URL without one takes the remembered choice, and is replaced by one that
   * says so (so back and forward always show the view of their URL). A change of the view alone loads nothing.
   */
  private applyUrl(params: ParamMap): void {
    let next = parseLibraryParams(params);
    const first = this.firstUrl;
    this.firstUrl = false;
    const remembered = first && viewParam(params) === null ? this.rememberedView : null;
    if (remembered !== null && remembered !== next.view) {
      next = { ...next, view: remembered };
      void this.router.navigate([], {
        relativeTo: this.route,
        queryParams: { ...listOptionParams(params), ...toLibraryParams(next) },
        replaceUrl: true,
      });
    }
    const previous = this.state();
    const previousOptions = this.optionParams();
    const nextOptions = listOptionParams(params);
    this.optionParams.set(nextOptions);
    this.state.set(next);
    this.remember(next.view);
    if (next.q !== this.committedQ) {
      this.committedQ = next.q;
      this.text.set(next.q);
    }
    if (!sameFilter(next.adv, this.committedAdv)) {
      this.committedAdv = next.adv;
      this.query.set(fromFilter(next.adv ?? undefined));
    }
    this.syncAddDialog(next.add);
    if (next.panel && !this.savedLoaded) {
      this.savedLoaded = true;
      this.refreshSaved();
    }
    if (first || !sameRequest(previous, next) || !sameOptions(previousOptions, nextOptions)) this.reload();
  }

  private remember(view: LibraryView): void {
    if (view === this.rememberedView) return;
    this.rememberedView = view;
    writeView(VIEW_STORAGE_KEY, view);
  }

  reload(): void {
    if (!this.ready()) return;
    const state = this.state();
    // the request positions only mean something while the query is what the request carries
    const paths = sameFilter(this.built().filter, state.adv) ? this.built().paths : new Map<string, number>();
    this.requests.next({ request: libraryRequest(state, this.options(), this.sortableKeys()), paths, filter: state.filter });
  }

  /** Navigates to the current state with changes; the URL is what the page then loads. */
  private go(patch: Partial<LibraryState>, replace = false, options = this.optionParams()): void {
    const next = { ...this.state(), ...patch };
    const queryParams = { ...options, ...toLibraryParams(next) };
    void this.router.navigate([], { relativeTo: this.route, queryParams, replaceUrl: replace });
  }

  // --- title text ------------------------------------------------------------------------------------------------

  protected onTitleInput(event: Event): void {
    this.text.set((event.target as HTMLInputElement).value);
    clearTimeout(this.typingTimer);
    this.typingTimer = setTimeout(() => this.commitTitle(), TYPING_DELAY_MS);
  }

  /** Enter filters at once. */
  titleEntered(): void {
    clearTimeout(this.typingTimer);
    this.commitTitle();
  }

  private commitTitle(): void {
    const q = this.text().trim();
    if (q === this.state().q.trim()) return;
    this.committedQ = q;
    this.go({ q, page: 0 }, true);
  }

  // --- quick filters, type, sort, paging ---------------------------------------------------------------------------

  setFilter(filter: QuickFilter): void {
    this.go({ filter, page: 0 });
  }

  /** The list / card switch: into the URL (a history entry of its own) and remembered by the browser. */
  setView(view: LibraryView): void {
    this.remember(view);
    this.go({ view });
  }

  /**
   * Type "Movies" takes the Watching quick filter away; if it was active, the filter falls back to All in the same
   * navigation, as if All had been picked. A sort the new type doesn't offer (Recently started for Movies, Runtime for
   * Series, Type for one type) is dropped the same way: the default sort applies. The control never does this itself.
   */
  setType(type: EntryType | null): void {
    const patch: Partial<LibraryState> = { type, page: 0 };
    if (!watchingShown(type) && this.state().filter === 'watching') patch.filter = 'all';
    const own = this.state().sort === null ? null : fieldSortOf(this.state().sort ?? '');
    if (own && !sortOffered(own.field, type)) patch.sort = null;
    this.go(patch);
  }

  /** The sort the user picked (`components/library-sort`): `<field>.asc|desc`. */
  setSort(sort: string): void {
    this.go({ sort, page: 0 });
  }

  /** A list option changed: its URL parameters are set (null removes one), a new URL entry like the other filters. */
  setOptions(change: Record<string, string | null>): void {
    const params: Record<string, string> = { ...this.optionParams() };
    for (const [key, value] of Object.entries(change)) {
      if (value === null) delete params[key];
      else params[key] = value;
    }
    this.go({ page: 0 }, false, params);
  }

  onPage(event: PageEvent): void {
    this.go({ page: event.pageIndex, size: event.pageSize });
  }

  // --- the Advanced panel and saved searches -----------------------------------------------------------------------

  togglePanel(): void {
    this.go({ panel: !this.state().panel }, true);
  }

  /** The advanced conditions of the query go to the URL (and so the list). */
  private commitAdvanced(): void {
    const adv = this.built().filter;
    if (sameFilter(adv, this.committedAdv)) return;
    this.committedAdv = adv;
    this.go({ adv, page: 0 }, true);
  }

  /** Removes the advanced conditions (the panel stays as it is). */
  clearAdvanced(): void {
    clearTimeout(this.advTimer);
    this.query.set(newGroup('AND'));
    this.conditionErrors.set({});
    this.committedAdv = null;
    this.go({ adv: null, page: 0 });
  }

  onLabelSearch(event: LabelSearch): void {
    if (event.field === 'actor') {
      this.actors.search(event.q);
      return;
    }
    const kind =
      event.field === 'tag' ||
      event.field === 'genre' ||
      event.field === 'studio' ||
      event.field === 'network' ||
      event.field === 'composer'
        ? event.field
        : event.field === 'director' || event.field === 'creator'
          ? 'filmmaker'
          : null;
    if (!kind) return;
    this.labels.search(kind, event.q);
  }

  /** Saves the advanced conditions and the sort in effect under a name (title, quick filter, type and paging are not part of it). */
  saveCurrent(name: string): void {
    // a saved search has its own root: its error positions start at `filter`, not at the advanced slot of the request
    const { filter, paths } = buildFilter(this.query(), this.fieldService.byKey());
    const sort = sortOf(this.sortKey());
    this.savedSearchService.create({ name, ...(filter ? { filter } : {}), sort }).subscribe({
      next: () => {
        this.errors.set([]);
        this.refreshSaved();
      },
      error: (err: unknown) => this.showErrors(errorsOf(err, 'The search could not be saved.'), paths),
    });
  }

  /** Replaces the advanced conditions and the sort by a saved search's, and opens the panel. */
  applySaved(saved: SavedSearch): void {
    clearTimeout(this.advTimer);
    const query = fromFilter(saved.filter);
    this.query.set(query);
    const adv = buildFilter(query, this.fieldService.byKey(), ADVANCED_PATH).filter;
    this.committedAdv = adv;
    this.go({ adv, sort: sortKeyOf(saved.sort), panel: true, page: 0 });
  }

  removeSaved(saved: SavedSearch): void {
    this.savedSearchService.delete(saved.id).subscribe({
      next: () => this.refreshSaved(),
      error: (err: unknown) => this.errors.set([failureMessage(err, 'The saved search could not be deleted.')]),
    });
  }

  private refreshSaved(): void {
    this.savedSearchService.list().subscribe({ next: (list) => this.saved.set(list), error: () => undefined });
  }

  // --- the add dialog ----------------------------------------------------------------------------------------------

  /** `+ Add`: the dialog is part of the URL (`add=1`); the history entry is replaced, as for the panel. */
  openAdd(): void {
    this.go({ add: true }, true);
  }

  /** Opens or closes the add dialog to match the URL. The add flow is loaded on demand (its own chunk). */
  private syncAddDialog(open: boolean): void {
    if (open && !this.addRef && !this.opening) {
      this.opening = true;
      void import('../../dialogs/add/add.page').then(({ AddPage }) => {
        this.opening = false;
        if (this.destroyed || !this.state().add || this.addRef) return;
        const ref = this.dialog.open<AddPage, AddDialogData, AddResult>(AddPage, {
          panelClass: 'add-dialog',
          width: '960px',
          maxWidth: '95vw',
          data: { start: 'choice' },
          autoFocus: '.choice-one',
          restoreFocus: true,
        });
        this.addRef = ref;
        const wizard = ref.componentInstance;
        ref.afterClosed().subscribe((closed) => {
          this.addRef = null;
          // closed any other way (Escape, a click beside it, the URL): what the wizard did is still handed over
          const result = closed ?? wizard.outcome();
          // Several entries and collection mode (step 28.10): one ranking overlay runs every new eligible entry's
          // rounds; the list is loaded again when it closes
          if (result?.rankingRun) {
            void this.rankingOverlay.openForNewEntries(result.rankingRun.entryIds, result.rankingRun.before);
          }
          if (this.destroyed) return;
          if (result?.note && result.entryId) {
            // a series that was created but could not start its watchthrough: the entry's page shows why (decision U7)
            void this.router.navigate(['/entries', result.entryId], { state: { [START_NOTE_STATE]: result.note } });
          } else if (result?.collection) {
            // a new collection: its page opens (its heading takes the focus)
            void this.router.navigate(['/collections', result.collection.id]);
          } else if (result) {
            // saved: the dialog just closes and the library stays, with the new entries in the list
            this.go({ add: false }, true);
            this.reload();
            if (result.strayEntries) {
              this.snackBar.open(strayEntriesMessage(result.strayEntries), undefined, {
                duration: MESSAGE_MS,
                politeness: 'polite',
              });
            }
            // One entry created as Watched or started as Watching: the new entry's ranking rounds (step 23.8, spec
            // 14.2); the list is loaded again when they close
            if (result.ranking && result.entryId) {
              void this.rankingOverlay.openForNewEntry(result.entryId, result.ranking.before);
            }
          } else if (this.state().add) {
            this.go({ add: false }, true);
          }
        });
      });
    } else if (!open && this.addRef) {
      this.addRef.close();
    }
  }

  // --- the ⋯ menu: ranking (step 23.8) -----------------------------------------------------------------------------

  /** The ⋯ menu opened: whether ranking can start is read again (it changes with every watch log). */
  loadRankStatus(): void {
    this.ranking.status().subscribe({
      next: (status) => this.canRank.set(status.canRank),
      error: () => this.canRank.set(null),
    });
  }

  /** "Rank entries": rounds until the person leaves (spec 14.3); the list is loaded again when the overlay closes. */
  rankEntries(): void {
    if (this.cannotRank()) return;
    void this.rankingOverlay.open();
  }

  // --- the entries' context menu -----------------------------------------------------------------------------------

  /**
   * Opens the menu for an entry where the item asked (at the pointer, or below the ⋮ button or the link). A series
   * being watched first reads its running watchthrough and seasons (which items exist depends on them).
   */
  openMenu(entry: Entry, request: LibraryMenuRequest): void {
    const origin: FocusTarget = { id: entry.id, source: request.source };
    const show = (running: RunningWatch | null) => {
      this.menuEntry.set(entry);
      this.menuActions.set(quickActions(entry, running));
      this.menuAt.set({ x: request.x, y: request.y });
      this.menuRunning = running;
      this.menuOrigin = origin;
      this.menuActed = false;
      const trigger = this.menuTrigger();
      if (trigger.menuOpen) trigger.closeMenu();
      // the anchor moves first, so the menu opens at its new place
      afterNextRender(() => trigger.openMenu(), { injector: this.injector });
    };
    if (entry.type !== 'SERIES' || entry.watchthroughStatus !== 'IN_PROGRESS') {
      show(null);
      return;
    }
    this.quick.running(entry.id).subscribe({
      next: (running) => {
        if (running) {
          show(running);
        } else {
          // its watchthrough ended since the list was loaded: show the list as it is now
          this.focusAfterLoad = origin;
          this.reload();
        }
      },
      error: (err: unknown) => {
        this.errors.set([failureMessage(err, `Could not load the actions for ${entry.title}.`)]);
        this.focus(origin);
      },
    });
  }

  /** The menu closed: without an action the focus goes back where the menu came from. */
  protected menuClosed(): void {
    this.menuIsOpen.set(false);
    const origin = this.menuOrigin;
    if (!this.menuActed && origin) this.focus(origin);
  }

  /** A menu item was picked. */
  protected run(action: QuickAction): void {
    const entry = this.menuEntry();
    const origin = this.menuOrigin;
    const running = this.menuRunning;
    if (!entry || !origin) return;
    this.menuActed = true;
    let call: Observable<QuickResult> | null = null;
    switch (action.id) {
      case 'watched':
        call =
          entry.type === 'MOVIE'
            ? this.quick.logViewing(entry)
            : running
              ? this.quick.finish(entry, running.watchthrough)
              : this.quick.startAndFinish(entry);
        break;
      case 'add-viewing':
        call = this.quick.logViewing(entry);
        break;
      case 'start-watching':
        call = this.quick.startWatching(entry);
        break;
      case 'next-episode': {
        const to = running && nextEpisode(running.seasons, running.at);
        if (running && to) call = this.quick.moveTo(entry, running, to, 'episode');
        break;
      }
      case 'next-season': {
        const to = running && nextSeason(running.seasons, running.at);
        if (running && to) call = this.quick.moveTo(entry, running, to, 'season');
        break;
      }
      case 'update-progress':
        if (running) {
          this.openProgress(entry, running, origin);
          return;
        }
        break;
    }
    if (call) this.perform(call, origin);
    else this.focus(origin);
  }

  /**
   * Add to collection… (step 28.9): the pick dialog, then the call; the message with Undo and the reload are the quick
   * actions' (a cancelled dialog puts the focus back).
   */
  protected addToCollection(): void {
    const entry = this.menuEntry();
    const origin = this.menuOrigin;
    if (!entry || !origin) return;
    this.menuActed = true;
    this.entryCollections.addTo(entry).subscribe({
      next: (added) => {
        if (added) this.perform(of({ message: added.message, undo: added.undo }), origin);
        else this.focus(origin);
      },
      error: (err: unknown) => {
        this.errors.set([failureMessage(err, 'The entry could not be added to the collection.')]);
        this.focus(origin);
      },
    });
  }

  /** Update progress…: the dialog; what it returns is saved like the other progress moves. */
  private openProgress(entry: Entry, running: RunningWatch, origin: FocusTarget): void {
    const ref = this.dialog.open<ProgressDialogComponent, ProgressDialogData, Position>(ProgressDialogComponent, {
      data: { title: entry.title, at: running.at, seasons: running.seasons },
      width: '420px',
      maxWidth: 'calc(100vw - 32px)',
      autoFocus: 'first-tabbable',
      restoreFocus: false,
    });
    this.progressRef = ref;
    ref.afterClosed().subscribe((to) => {
      this.progressRef = null;
      if (to) this.perform(this.quick.moveTo(entry, running, to, 'set'), origin);
      else this.focus(origin);
    });
  }

  /** Runs an action: its message with Undo, and the library loads again; a failure is listed above the results. */
  private perform(call: Observable<QuickResult>, origin: FocusTarget): void {
    call.subscribe({
      next: (result) => {
        const ref = this.snackBar.open(result.message, result.undo ? 'Undo' : undefined, {
          duration: MESSAGE_MS,
          politeness: 'polite',
        });
        const undo = result.undo;
        if (undo) ref.onAction().subscribe(() => this.undo(undo, origin));
        this.focusAfterLoad = origin;
        this.reload();
      },
      error: (err: unknown) => {
        this.errors.set([failureMessage(err, 'The action could not be done.')]);
        this.focus(origin);
      },
    });
  }

  private undo(undo: () => Observable<unknown>, origin: FocusTarget): void {
    undo().subscribe({
      next: () => {
        this.focusAfterLoad = origin;
        this.reload();
      },
      error: (err: unknown) => this.errors.set([failureMessage(err, 'The change could not be undone.')]),
    });
  }

  /** The entry's ⋮ button or link, or the title search when the entry is not listed any more. */
  private focus(target: FocusTarget): void {
    const link = this.host.nativeElement.querySelector(`.entry-row[data-id="${CSS.escape(target.id)}"]`);
    const item = link?.closest('app-library-item');
    const el = target.source === 'button' ? item?.querySelector<HTMLElement>('.more') : (link as HTMLElement | null);
    if (el) el.focus();
    else this.host.nativeElement.querySelector<HTMLElement>('.title-input')?.focus();
  }

  // --- display -----------------------------------------------------------------------------------------------------

  /**
   * The running watchthroughs of the series in the list that are being watched (episode and progress bar). The
   * continue-watching request is only made when the page has such a series, and a failure only leaves them out.
   */
  private withProgress(items: Entry[]) {
    if (!items.some((e) => e.watchthroughStatus === 'IN_PROGRESS')) return of<ReadonlyMap<string, Watchthrough>>(new Map());
    return this.watchService.continueWatching().pipe(
      map((list: ContinueWatchingItem[]) => new Map(list.map((i) => [i.entry.id, i.watchthrough]))),
      catchError(() => of<ReadonlyMap<string, Watchthrough>>(new Map())),
    );
  }

  /** What a screen reader hears when the list changes: only the count the visible list shows (review R74). */
  protected readonly resultText = computed(() => {
    if (!this.loaded()) return '';
    const n = this.total();
    return n === 0 ? 'No entries' : n === 1 ? '1 entry' : `${n} entries`;
  });

  /** The one wording of an empty list: "match" when a filter, search or the advanced panel narrows it. */
  protected emptyText(): string {
    const s = this.state();
    if (s.filter === 'watching' && s.q.trim() === '' && s.type === null && s.adv === null && this.options().length === 0) {
      return 'No series in progress.';
    }
    return this.narrowed() ? 'No entries match.' : 'No entries yet.';
  }

  /** A condition's errors go under its row; the rest (sort, limits, a failure) is listed above the results. */
  private showErrors(errors: Record<string, string>, paths: Map<string, number>): void {
    if (errors['request']) {
      this.errors.set([errors['request']]);
      this.conditionErrors.set({});
      return;
    }
    const { byCondition, rest } = splitSearchErrors(errors, paths);
    this.conditionErrors.set(byCondition);
    this.errors.set(readableErrors(rest));
  }
}

function sameOptions(a: Readonly<Record<string, string>>, b: Readonly<Record<string, string>>): boolean {
  return JSON.stringify(a) === JSON.stringify(b);
}
