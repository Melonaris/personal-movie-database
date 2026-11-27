import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule, MatMenuTrigger } from '@angular/material/menu';
import { ActivatedRoute, ParamMap, Router } from '@angular/router';
import { catchError, EMPTY, map, Subject, switchMap } from 'rxjs';
import { GenreCardComponent, GenreMenuRequest } from '../../components/genre-card/genre-card.component';
import { GenreListOptionsComponent, LIST_OPTIONS_OFFERED } from '../../components/genre-list-options/genre-list-options.component';
import { SortSelectComponent, SortSelectOption } from '../../components/sort-select/sort-select.component';
import { GenreListItem, GenreSort } from '../../models/genre.model';
import { GenreService } from '../../services/genre.service';
import { LabelOptionsService } from '../../services/label-options.service';
import { failureMessage } from '../../utils/api-error';
import { filterListOptions, listOptionParams } from '../../utils/genre-list-options';
import { GenreMenuOption, genreMenuOptions, withGenreChange } from '../../utils/genre-options';
import {
  DEFAULT_GENRES_STATE,
  GenresState,
  MAX_GENRE_TEXT,
  genreCountText,
  genresRequest,
  parseGenresParams,
  toGenresParams,
} from '../../utils/genres-query';

/** How long the name input waits after the last keystroke before it filters the list (the Actors page's). */
export const SEARCH_DELAY_MS = 300;

/** Where the focus goes back to after the menu or a change: a card's ⋮ button or its link. */
interface FocusTarget {
  id: string;
  source: GenreMenuRequest['source'];
}

const GENRE_SORTS: SortSelectOption<GenreSort>[] = [
  { value: 'name', label: 'By name' },
  { value: 'entries', label: 'Most entries' },
];

/**
 * The Genres page (docs/drafts/genres-page.md): every genre a live entry the session can see carries, with its entry
 * count, searchable by name and sorted by name or by entry count. A card opens the library filtered by its genre.
 * The state lives in the URL (`utils/genres-query`: `q`, `sort=entries`; defaults not written); the page loads what the
 * URL says through `GET /api/genres/browse` (the last request wins).
 *
 * The full build's menu (`utils/genre-options`) is opened from a card's ⋮ button, its right-click or the menu key;
 * saving goes through `LabelOptionsService` and the card changes in place.
 */
@Component({
  selector: 'app-genres-page',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    GenreCardComponent,
    GenreListOptionsComponent,
    SortSelectComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './genres.page.html',
  styleUrl: './genres.page.scss',
})
export class GenresPage {
  private readonly genres = inject(GenreService);
  private readonly labelOptions = inject(LabelOptionsService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  /** The state the URL describes. */
  readonly state = signal<GenresState>(DEFAULT_GENRES_STATE);
  protected readonly sortOptions: SortSelectOption<GenreSort>[] = GENRE_SORTS;
  /** Whether the list options draw anything: then the Sort sits in their row, else beside the search. */
  protected readonly optionsOffered = LIST_OPTIONS_OFFERED;
  protected readonly maxText = MAX_GENRE_TEXT;
  /** The name input's text: ahead of the URL while the user types. */
  readonly text = signal('');
  readonly items = signal<GenreListItem[]>([]);
  /** The list options the URL carries (the full build's Only hidden); the page shows what they leave in view. */
  protected readonly optionParams = signal<Record<string, string>>({});
  protected readonly shown = computed(() => filterListOptions(this.items(), this.optionParams()));
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);
  /** The name text the shown results were filtered by (for the empty text). */
  private readonly shownQ = signal('');

  /** "23 genres" beside the sort (a polite live region). */
  protected readonly countText = computed(() => (this.loaded() ? genreCountText(this.shown().length) : ''));
  protected readonly emptyText = computed(() => {
    const q = this.shownQ();
    if (q) return `No genre matches "${q}".`;
    return this.items().length ? 'Nothing matches these options.' : 'No genres yet.';
  });

  /** The genre whose menu is open, and where the menu opens (viewport coordinates). */
  protected readonly menuItem = signal<GenreListItem | null>(null);
  protected readonly menuAt = signal({ x: 0, y: 0 });
  /** The menu's items for that genre (none in the normal build, where no menu opens). */
  protected readonly menuOptions = computed<GenreMenuOption[]>(() => {
    const item = this.menuItem();
    return item ? genreMenuOptions(item) : [];
  });
  protected readonly menuLabel = computed(() => {
    const item = this.menuItem();
    return item ? `Actions for ${item.genre.name}` : '';
  });
  protected readonly menuTrigger = viewChild.required(MatMenuTrigger);
  protected readonly menuIsOpen = signal(false);
  protected readonly searchInput = viewChild<ElementRef<HTMLInputElement>>('searchInput');
  private menuOrigin: FocusTarget | null = null;
  private menuActed = false;
  /** Where the focus goes once the next load is shown. */
  private focusAfterLoad: FocusTarget | null = null;

  /** The last name text this page wrote to (or took from) the URL, so typing is never overwritten by its own echo. */
  private committedQ = '';
  private firstUrl = true;
  private typingTimer: ReturnType<typeof setTimeout> | undefined;

  /** Every load goes through here; `switchMap` drops an older request, so the last one always wins. */
  private readonly requests = new Subject<GenresState>();

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.typingTimer));
    this.requests
      .pipe(
        switchMap((state) =>
          this.genres.browse(genresRequest(state)).pipe(
            map((items) => ({ items, state })),
            catchError((err: unknown) => {
              this.error.set(failureMessage(err, 'Could not load the genres.'));
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ items, state }) => {
        this.items.set(items);
        this.shownQ.set(state.q.trim());
        this.loaded.set(true);
        this.error.set(null);
        const target = this.focusAfterLoad;
        this.focusAfterLoad = null;
        if (target) afterNextRender(() => this.focus(target), { injector: this.injector });
      });
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((params) => this.applyUrl(params));
  }

  /** Takes over a state from the URL and loads it when the request changes (a change of the sort or text). */
  private applyUrl(params: ParamMap): void {
    const next = parseGenresParams(params);
    this.optionParams.set(listOptionParams(params));
    const first = this.firstUrl;
    this.firstUrl = false;
    const previous = this.state();
    this.state.set(next);
    if (next.q !== this.committedQ) {
      this.committedQ = next.q;
      this.text.set(next.q);
    }
    if (first || previous.q.trim() !== next.q.trim() || previous.sort !== next.sort) this.reload();
  }

  /** Loads the list the state describes (again). */
  reload(): void {
    this.requests.next(this.state());
  }

  /** Navigates to the state with changes; the URL is what the page then loads. */
  private go(patch: Partial<GenresState>, replace = false): void {
    const next = { ...this.state(), ...patch };
    this.navigate({ ...toGenresParams(next), ...this.optionParams() }, replace);
  }

  private navigate(queryParams: Record<string, string>, replace: boolean): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams, replaceUrl: replace });
  }

  /** An option changed: the URL keeps the state and the other options, and sets or removes the changed ones. */
  protected setOptions(change: Record<string, string | null>): void {
    const params: Record<string, string> = { ...this.optionParams() };
    for (const [key, value] of Object.entries(change)) {
      if (value === null) delete params[key];
      else params[key] = value;
    }
    this.navigate({ ...toGenresParams(this.state()), ...params }, false);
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
    this.go({ q }, true);
  }

  setSort(sort: GenreSort): void {
    this.go({ sort });
  }

  // --- the menu (full build) ---------------------------------------------------------------------------------------

  /** Opens the menu for a card where the card asked (at the pointer, or below its link or ⋮ button). */
  protected openMenu(item: GenreListItem, request: GenreMenuRequest): void {
    this.menuItem.set(item);
    this.menuAt.set({ x: request.x, y: request.y });
    this.menuOrigin = { id: item.genre.id, source: request.source };
    this.menuActed = false;
    const trigger = this.menuTrigger();
    if (trigger.menuOpen) trigger.closeMenu();
    // the anchor moves first, so the menu opens at its new place
    afterNextRender(() => trigger.openMenu(), { injector: this.injector });
  }

  /** The menu closed: without an action the focus goes back to the card. */
  protected menuClosed(): void {
    this.menuIsOpen.set(false);
    const origin = this.menuOrigin;
    if (!this.menuActed && origin) this.focus(origin);
  }

  /** Saves the picked option, then changes the card in place (no reload). */
  protected saveOption(option: GenreMenuOption): void {
    const item = this.menuItem();
    if (!item) return;
    this.menuActed = true;
    const origin = this.menuOrigin;
    this.labelOptions.save('genre', item.genre.id, option.change).subscribe({
      next: () => {
        this.items.update((list) =>
          list.map((i) => (i.genre.id === item.genre.id ? withGenreChange(i, option.change) : i)),
        );
        if (origin) afterNextRender(() => this.focus(origin), { injector: this.injector });
      },
      error: (err: unknown) => {
        this.error.set(failureMessage(err, 'The genre could not be saved.'));
        if (origin) this.focus(origin);
      },
    });
  }

  /** The card's ⋮ button or its link. */
  private focus(target: FocusTarget): void {
    const card = this.host.nativeElement.querySelector(`.genre[data-id="${CSS.escape(target.id)}"]`);
    const el = card?.querySelector<HTMLElement>(target.source === 'button' ? '.more' : '.genre-link');
    if (el) el.focus();
    else this.searchInput()?.nativeElement.focus();
  }
}
