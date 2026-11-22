import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatListModule } from '@angular/material/list';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSelectModule } from '@angular/material/select';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { catchError, EMPTY, map, of, Subject, switchMap } from 'rxjs';
import { ItemBadgeComponent } from '../../components/item-badge/item-badge.component';
import { ListOptionsComponent } from '../../components/list-options/list-options.component';
import { Entry } from '../../models/entry.model';
import { ContinueWatchingItem } from '../../models/watch.model';
import { EntryType } from '../../models/field.model';
import { FilterCondition, SearchRequest, SortDir } from '../../models/search.model';
import { FieldService } from '../../services/field.service';
import { SearchService } from '../../services/search.service';
import { WatchService } from '../../services/watch.service';
import { describeEntry, hasOpenTask } from '../../utils/field-format';
import { errorsOf } from '../../utils/field-values';
import { readableErrors } from '../../utils/api-error';
import {
  DEFAULT_STATE,
  LibraryState,
  QUICK_FILTERS,
  QuickFilter,
  SORT_PRESETS,
  effectiveSort,
  fieldSortKey,
  fieldSortOf,
  libraryRequest,
  parseLibraryParams,
  toLibraryParams,
} from '../../utils/library-query';
import { fieldLabel } from '../../utils/search-query';
import { formatProgress } from '../../utils/watch-format';

/** How long the title input waits after the last keystroke before it filters the list. */
export const TYPING_DELAY_MS = 300;

/**
 * The library (plan.md → Feature 8): one page for browsing and searching. Its state lives in the URL's query
 * parameters (`utils/library-query`); every change navigates (typing replaces the history entry), and the page loads
 * what the URL says through the search endpoint. Quick filters, type, title text and the list options' conditions are
 * combined with AND.
 */
@Component({
  selector: 'app-list-page',
  imports: [
    RouterLink,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatInputModule,
    MatListModule,
    MatPaginatorModule,
    MatSelectModule,
    ItemBadgeComponent,
    ListOptionsComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './list.page.html',
  styleUrl: './list.page.scss',
})
export class ListPage implements OnInit {
  private readonly searchService = inject(SearchService);
  private readonly watchService = inject(WatchService);
  private readonly fieldService = inject(FieldService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly quickFilters = QUICK_FILTERS;
  protected readonly presets = SORT_PRESETS;

  /** The state the URL describes. */
  readonly state = signal<LibraryState>(DEFAULT_STATE);
  /** The title input's text: ahead of the URL while the user types. */
  readonly text = signal('');
  /** The list options' extra conditions (not part of the URL). */
  readonly options = signal<FilterCondition[]>([]);
  readonly entries = signal<Entry[]>([]);
  /** Entry id → the progress line of a series being watched (from GET /api/continue-watching). */
  readonly progress = signal<ReadonlyMap<string, string>>(new Map());
  readonly total = signal(0);
  readonly loaded = signal(false);
  readonly errors = signal<string[]>([]);
  protected readonly fields = this.fieldService.fields;
  /** The field list is here (or failed to load): the first request waits for it, to know which sorts exist. */
  private readonly ready = signal(false);

  private readonly statusField = computed(() => this.fieldService.field('status'));
  private readonly sortableFields = computed(() => this.fieldService.fields().filter((f) => f.sortable));
  private readonly sortableKeys = computed(() => new Set(this.sortableFields().map((f) => f.key)));
  /** The fields the sort select offers next to the presets. */
  protected readonly sortFields = computed(() =>
    this.sortableFields().map((f) => ({ key: f.key, label: fieldLabel(f) })),
  );
  /** The sort key in effect (a preset key or `<field>.asc|desc`). */
  protected readonly sortKey = computed(() => effectiveSort(this.state(), this.sortableKeys()));
  protected readonly fieldSort = computed(() => fieldSortOf(this.sortKey()));
  /** The select's value: a preset key, or `field:<key>` for a field sort. */
  protected readonly sortChoice = computed(() => {
    const field = this.fieldSort();
    return field ? `field:${field.field}` : this.sortKey();
  });
  /** Whether any criterion narrows the list (for the empty text). */
  protected readonly narrowed = computed(() => {
    const s = this.state();
    return s.q.trim() !== '' || s.filter !== 'all' || s.type !== null || this.options().length > 0;
  });

  /** The last title text this page wrote to (or took from) the URL, so typing is never overwritten by its own echo. */
  private committedQ = '';
  private typingTimer: ReturnType<typeof setTimeout> | undefined;

  /** Every reload goes through here; `switchMap` drops an older request, so the last one always wins. */
  private readonly requests = new Subject<SearchRequest>();

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.typingTimer));
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((params) => this.applyUrl(parseLibraryParams(params)));
    this.requests
      .pipe(
        switchMap((request) =>
          this.searchService.search(request).pipe(
            switchMap((p) => this.withProgress(p.items).pipe(map((progress) => ({ p, progress })))),
            catchError((err: unknown) => {
              this.showErrors(errorsOf(err, 'Could not load the list.'));
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ p, progress }) => {
        this.entries.set(p.items);
        this.progress.set(progress);
        this.total.set(p.total);
        this.loaded.set(true);
        this.errors.set([]);
      });
  }

  ngOnInit(): void {
    const done = () => {
      this.ready.set(true);
      this.reload();
    };
    this.fieldService.load().subscribe({ next: done, error: done });
  }

  /** Takes over a state from the URL (first load, a click, back / forward) and loads it. */
  private applyUrl(next: LibraryState): void {
    this.state.set(next);
    if (next.q !== this.committedQ) {
      this.committedQ = next.q;
      this.text.set(next.q);
    }
    this.reload();
  }

  reload(): void {
    if (!this.ready()) return;
    this.requests.next(libraryRequest(this.state(), this.options(), this.sortableKeys()));
  }

  /** Navigates to the current state with changes; the URL is what the page then loads. */
  private go(patch: Partial<LibraryState>, replace = false): void {
    const next = { ...this.state(), ...patch };
    void this.router.navigate([], { relativeTo: this.route, queryParams: toLibraryParams(next), replaceUrl: replace });
  }

  // --- title text ------------------------------------------------------------------------------------------------

  protected onTitleInput(event: Event): void {
    this.text.set((event.target as HTMLInputElement).value);
    clearTimeout(this.typingTimer);
    this.typingTimer = setTimeout(() => this.commitTitle(), TYPING_DELAY_MS);
  }

  /** Enter filters at once. */
  protected titleEntered(): void {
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

  setType(type: EntryType | null): void {
    this.go({ type, page: 0 });
  }

  /** The sort select: a preset, or a field (ascending until the direction is changed). */
  setSortChoice(choice: string): void {
    if (choice.startsWith('field:')) {
      const field = choice.slice('field:'.length);
      this.go({ sort: fieldSortKey(field, this.fieldSort()?.dir ?? 'ASC'), page: 0 });
    } else {
      this.go({ sort: choice, page: 0 });
    }
  }

  setSortDir(dir: SortDir): void {
    const field = this.fieldSort();
    if (field) this.go({ sort: fieldSortKey(field.field, dir), page: 0 });
  }

  setOptions(conditions: FilterCondition[]): void {
    this.options.set(conditions);
    if (this.state().page > 0) {
      this.go({ page: 0 });
    } else {
      this.reload();
    }
  }

  onPage(event: PageEvent): void {
    this.go({ page: event.pageIndex, size: event.pageSize });
  }

  // --- display -----------------------------------------------------------------------------------------------------

  /**
   * The progress lines of the series in the list that are being watched. The continue-watching request is only made when
   * the page has such a series, and a failure only leaves the lines out.
   */
  private withProgress(items: Entry[]) {
    if (!items.some((e) => e.watchthroughStatus === 'IN_PROGRESS')) return of<ReadonlyMap<string, string>>(new Map());
    return this.watchService.continueWatching().pipe(
      map((list: ContinueWatchingItem[]) => new Map(list.map((i) => [i.entry.id, formatProgress(i.watchthrough)]))),
      catchError(() => of<ReadonlyMap<string, string>>(new Map())),
    );
  }

  /** The line under a series being watched: "Watching · S1E6 of 9 · 13/24 episodes". */
  protected progressLine(e: Entry): string | null {
    if (e.watchthroughStatus !== 'IN_PROGRESS') return null;
    const progress = this.progress().get(e.id);
    return progress ? `Watching · ${progress}` : 'Watching';
  }

  /** An entry with an open task (the Tasks page's rule) gets a "Needs input" badge. */
  protected needsInput(e: Entry): boolean {
    return hasOpenTask(e, this.fields());
  }

  protected describe(e: Entry): string {
    return describeEntry(e, this.statusField());
  }

  protected emptyText(): string {
    const s = this.state();
    if (s.filter === 'watching' && s.q.trim() === '' && s.type === null && s.adv === null && this.options().length === 0) {
      return 'Nothing in progress. Start a series on its page.';
    }
    return this.narrowed() || s.adv !== null ? 'Nothing matches.' : 'Nothing here yet.';
  }

  private showErrors(errors: Record<string, string>): void {
    this.errors.set(errors['request'] ? [errors['request']] : readableErrors(errors));
  }
}
