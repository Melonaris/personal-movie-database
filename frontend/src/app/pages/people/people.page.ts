import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { ActivatedRoute, ParamMap, Router } from '@angular/router';
import { catchError, EMPTY, map, Subject, switchMap } from 'rxjs';
import { PersonItemComponent } from '../../components/person-item/person-item.component';
import { SegmentedControlComponent, SegmentedOption } from '../../components/segmented-control/segmented-control.component';
import { PeopleRequest, PersonListItem } from '../../models/cast.model';
import { PersonService } from '../../services/person.service';
import { failureMessage } from '../../utils/api-error';
import { LibraryView } from '../../utils/library-query';
import {
  DEFAULT_PEOPLE_STATE,
  MAX_NAME_TEXT,
  PEOPLE_PAGE_SIZES,
  PEOPLE_SORTS,
  PEOPLE_VIEWS,
  PeopleSort,
  PeopleState,
  parsePeopleParams,
  peopleRequest,
  peopleViewParam,
  samePeopleRequest,
  toPeopleParams,
} from '../../utils/people-query';

/** How long the name input waits after the last keystroke before it filters the list. */
export const SEARCH_DELAY_MS = 300;

/** Where the browser remembers the list / card choice of this page (plan.md → Feature 13; the URL's `view` wins). */
export const ACTORS_VIEW_STORAGE_KEY = 'pmdb.actors-view';

/** The stored list / card choice; null when there is none or the storage cannot be read (private mode, blocked). */
function storedView(): LibraryView | null {
  try {
    const v = localStorage.getItem(ACTORS_VIEW_STORAGE_KEY);
    return v === 'cards' || v === 'list' ? v : null;
  } catch {
    return null;
  }
}

/** Remembers the list / card choice; a storage that cannot be written is ignored. */
function storeView(view: LibraryView): void {
  try {
    localStorage.setItem(ACTORS_VIEW_STORAGE_KEY, view);
  } catch {
    // nothing remembered; the URL still carries the view
  }
}

/**
 * The Actors page (step 22, plan.md → Feature 13): every actor the session can see, searchable by name, sorted by
 * name or by entry count, filtered to those without a picture, as rows or cards, in pages. Its state lives in the
 * URL's query parameters (`utils/people-query`); every control navigates (typing replaces the history entry), and the
 * page loads what the URL says through `GET /api/people/browse` (the last request wins).
 */
@Component({
  selector: 'app-people-page',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatPaginatorModule,
    PersonItemComponent,
    SegmentedControlComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './people.page.html',
  styleUrl: './people.page.scss',
})
export class PeoplePage {
  private readonly people = inject(PersonService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  /** The state the URL describes. */
  readonly state = signal<PeopleState>(DEFAULT_PEOPLE_STATE);
  protected readonly sortOptions: SegmentedOption<PeopleSort>[] = PEOPLE_SORTS;
  protected readonly viewOptions: SegmentedOption<LibraryView>[] = PEOPLE_VIEWS;
  protected readonly pageSizes = PEOPLE_PAGE_SIZES;
  protected readonly maxText = MAX_NAME_TEXT;
  /** The name input's text: ahead of the URL while the user types. */
  readonly text = signal('');
  readonly items = signal<PersonListItem[]>([]);
  readonly total = signal(0);
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);
  /** The state of the results shown (the URL's runs ahead while a change loads). */
  private readonly shown = signal<PeopleState>(DEFAULT_PEOPLE_STATE);
  /** A new results block (which fades in) for every sort, filter, page and view the results are shown with. */
  protected readonly resultsKey = computed(() => blockKey(this.shown(), this.state().view));
  /** The results fade out while a changed sort, filter or page loads. */
  protected readonly leaving = computed(() => this.loaded() && blockKey(this.shown()) !== blockKey(this.state()));

  protected readonly searchInput = viewChild<ElementRef<HTMLInputElement>>('searchInput');

  /** The last name text this page wrote to (or took from) the URL, so typing is never overwritten by its own echo. */
  private committedQ = '';
  /** The first URL the page reads: the only one where a missing `view` means the remembered choice. */
  private firstUrl = true;
  /** The view the browser remembers (or null), so it is only written when it changes. */
  private rememberedView = storedView();
  private typingTimer: ReturnType<typeof setTimeout> | undefined;

  /** Every load goes through here; `switchMap` drops an older request, so the last one always wins. */
  private readonly requests = new Subject<{ state: PeopleState; request: PeopleRequest }>();

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.typingTimer));
    this.requests
      .pipe(
        switchMap(({ state, request }) =>
          this.people.browse(request).pipe(
            map((page) => ({ page, state })),
            catchError((err: unknown) => {
              this.shown.set(state);
              this.error.set(failureMessage(err, 'Could not load the actors.'));
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ page, state }) => {
        // a page past the last one (a bookmark, or actors filtered away since): go to the last page that exists
        // instead of an empty list next to a paginator that counts actors (like the library, review R68)
        if (page.items.length === 0 && page.total > 0 && page.page > 0 && page.size > 0) {
          this.go({ page: Math.ceil(page.total / page.size) - 1 }, true);
          return;
        }
        this.items.set(page.items);
        this.total.set(page.total);
        this.shown.set(state);
        this.loaded.set(true);
        this.error.set(null);
      });
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((params) => this.applyUrl(params));
  }

  /**
   * Takes over a state from the URL (first load, a click, back / forward) and loads it. The view: a `view` in the URL
   * wins and is remembered; only the first URL without one takes the remembered choice, and is replaced by one that
   * says so (so back and forward always show the view of their URL). A change of the view alone loads nothing.
   */
  private applyUrl(params: ParamMap): void {
    let next = parsePeopleParams(params);
    const first = this.firstUrl;
    this.firstUrl = false;
    const remembered = first && peopleViewParam(params) === null ? this.rememberedView : null;
    if (remembered !== null && remembered !== next.view) {
      next = { ...next, view: remembered };
      void this.router.navigate([], { relativeTo: this.route, queryParams: toPeopleParams(next), replaceUrl: true });
    }
    const previous = this.state();
    this.state.set(next);
    this.remember(next.view);
    if (next.q !== this.committedQ) {
      this.committedQ = next.q;
      this.text.set(next.q);
    }
    if (first || !samePeopleRequest(previous, next)) this.reload();
  }

  private remember(view: LibraryView): void {
    if (view === this.rememberedView) return;
    this.rememberedView = view;
    storeView(view);
  }

  /** Loads the page the URL describes (again). */
  reload(): void {
    const state = this.state();
    this.requests.next({ state, request: peopleRequest(state) });
  }

  /** Navigates to the current state with changes; the URL is what the page then loads. */
  private go(patch: Partial<PeopleState>, replace = false): void {
    const next = { ...this.state(), ...patch };
    void this.router.navigate([], { relativeTo: this.route, queryParams: toPeopleParams(next), replaceUrl: replace });
  }

  // --- the name search ---------------------------------------------------------------------------------------------

  protected onSearchInput(event: Event): void {
    this.text.set((event.target as HTMLInputElement).value);
    clearTimeout(this.typingTimer);
    this.typingTimer = setTimeout(() => this.commitSearch(), SEARCH_DELAY_MS);
  }

  /** Enter filters at once. */
  searchEntered(): void {
    clearTimeout(this.typingTimer);
    this.commitSearch();
  }

  /** The clear button: no name filter, at once; the focus stays in the input. */
  clearSearch(): void {
    clearTimeout(this.typingTimer);
    this.text.set('');
    this.commitSearch();
    this.searchInput()?.nativeElement.focus();
  }

  private commitSearch(): void {
    const q = this.text().trim();
    if (q === this.state().q.trim()) return;
    this.committedQ = q;
    this.go({ q, page: 0 }, true);
  }

  // --- sort, filter, view, paging ----------------------------------------------------------------------------------

  setSort(sort: PeopleSort): void {
    this.go({ sort, page: 0 });
  }

  toggleNoPicture(): void {
    this.go({ noPicture: !this.state().noPicture, page: 0 });
  }

  /** The list / card switch: into the URL (a history entry of its own) and remembered by the browser. */
  setView(view: LibraryView): void {
    this.remember(view);
    this.go({ view });
  }

  onPage(event: PageEvent): void {
    this.go({ page: event.pageIndex, size: event.pageSize });
  }

  // --- display -----------------------------------------------------------------------------------------------------

  /** The count beside the heading (a polite live region): "214 actors", "12 actors without a picture". */
  protected readonly countText = computed(() => {
    if (!this.loaded()) return '';
    const n = this.total();
    const actors = n === 1 ? '1 actor' : `${n} actors`;
    return this.shown().noPicture ? `${actors} without a picture` : actors;
  });

  /** What the page says when nothing is listed. */
  protected readonly emptyText = computed(() => {
    const s = this.shown();
    const q = s.q.trim();
    if (q) return `No actor matches "${q}".`;
    if (s.noPicture) return 'Every actor has a picture.';
    return 'No actors yet. Add them to an entry from TMDB or by hand on the entry page.';
  });

  /** The name text the shown results were filtered by (their highlight). */
  protected readonly shownQ = computed(() => this.shown().q.trim());
}

/** What makes the results a new block: everything but the name text (and, for `leaving`, the view). */
function blockKey(state: PeopleState, view: LibraryView | null = null): string {
  return `${state.sort}|${state.noPicture}|${state.page}|${state.size}|${view ?? ''}`;
}
