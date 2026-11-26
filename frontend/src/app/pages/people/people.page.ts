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
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatMenuModule, MatMenuTrigger } from '@angular/material/menu';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, ParamMap, Router } from '@angular/router';
import { catchError, EMPTY, map, Observable, Subject, switchMap } from 'rxjs';
import {
  PeopleListOptionsComponent,
  listOptionParams,
  listOptionRequest,
  listOptionWord,
} from '../../components/people-list-options/people-list-options.component';
import { PersonItemComponent, PersonMenuRequest } from '../../components/person-item/person-item.component';
import {
  PersonMenuOption,
  PersonMenuOptionsComponent,
  personMenuOptions,
} from '../../components/person-menu-options/person-menu-options.component';
import {
  PictureDialogComponent,
  PictureDialogData,
  pictureDialogHeading,
} from '../../components/picture-dialog/picture-dialog.component';
import { SegmentedControlComponent, SegmentedOption } from '../../components/segmented-control/segmented-control.component';
import { PeopleRequest, PersonListItem } from '../../models/cast.model';
import { PersonOptionsService } from '../../services/person-options.service';
import { PersonService } from '../../services/person.service';
import { failureMessage, readableErrors } from '../../utils/api-error';
import { errorsOf } from '../../utils/field-values';
import { LibraryView } from '../../utils/library-query';
import { prefersReducedMotion } from '../../utils/motion';
import { readView, writeView } from '../../utils/view-storage';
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

/**
 * How long a row that got a picture slides out of the No picture yet list before the page loads again: the same
 * time as `--pmdb-motion-slow`, which the `.leaving-row` animation takes (both 0 under reduced motion).
 */
export const LEAVE_MS = 300;

/** How long the message after a picture change (with Undo) stays: 15 s, long enough to tab to Undo (review R122). */
export const MESSAGE_MS = 15000;

/** Where the focus goes back to after the menu, the dialog or a change: an actor's ⋮ button or its row. */
interface FocusTarget {
  id: string;
  source: PersonMenuRequest['source'];
}

/** One load: the state it is for, its request, and the list options' URL parameters. */
interface Load {
  state: PeopleState;
  extra: Readonly<Record<string, string>>;
  request: PeopleRequest;
}

/**
 * The Actors page (step 22, plan.md → Feature 13): every actor the session can see, searchable by name, sorted by
 * name or by entry count, filtered to those without a picture, as rows or cards, in pages. Its state lives in the
 * URL's query parameters (`utils/people-query`, plus the list options' own ones); every control navigates (typing
 * replaces the history entry), and the page loads what the URL says through `GET /api/people/browse` (the last
 * request wins).
 *
 * The context menu (right-click, long-press, the ⋮ button, the menu key or Shift+F10 on a row) sets, changes or
 * removes the picture: the dialog with the picture input (`components/picture-dialog`), the existing picture
 * endpoints, a message with Undo, a row that leaves the No picture yet list sliding out, and the focus back on the ⋮
 * button or the row (the search when the row is gone).
 */
@Component({
  selector: 'app-people-page',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    MatPaginatorModule,
    PeopleListOptionsComponent,
    PersonItemComponent,
    PersonMenuOptionsComponent,
    SegmentedControlComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './people.page.html',
  styleUrl: './people.page.scss',
})
export class PeoplePage {
  private readonly people = inject(PersonService);
  private readonly personOptions = inject(PersonOptionsService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

  /** The state the URL describes. */
  readonly state = signal<PeopleState>(DEFAULT_PEOPLE_STATE);
  /** The list options' own URL parameters in effect. */
  readonly extra = signal<Readonly<Record<string, string>>>({});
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
  /** The load whose results are shown (the URL's state runs ahead while a change loads). */
  private readonly shown = signal<Load>({ state: DEFAULT_PEOPLE_STATE, extra: {}, request: { page: 0, size: 0 } });
  /** A new results block (which fades in) for every sort, filter, page and view the results are shown with. */
  protected readonly resultsKey = computed(() => blockKey(this.shown().state, this.shown().extra, this.state().view));
  /** The results fade out while a changed sort, filter or page loads. */
  protected readonly leaving = computed(
    () => this.loaded() && blockKey(this.shown().state, this.shown().extra) !== blockKey(this.state(), this.extra()),
  );
  /** Actors whose rows slide out of the No picture yet list (they have a picture now). */
  protected readonly leavingIds = signal<ReadonlySet<string>>(new Set());

  /** The actor the context menu is for, and where it opens (viewport coordinates). */
  protected readonly menuItem = signal<PersonListItem | null>(null);
  protected readonly menuAt = signal({ x: 0, y: 0 });
  /** The full build's extra menu items for the menu's actor (none in the normal build). */
  protected readonly menuOptions = computed(() => {
    const item = this.menuItem();
    return item ? personMenuOptions(item.person) : [];
  });
  /** The menu's accessible name. */
  protected readonly menuLabel = computed(() => {
    const item = this.menuItem();
    return item ? `Actions for ${item.person.name}` : '';
  });
  protected readonly menuTrigger = viewChild.required(MatMenuTrigger);
  /** The menu is open (the ⋮ button's `aria-expanded`). */
  protected readonly menuIsOpen = signal(false);
  protected readonly searchInput = viewChild<ElementRef<HTMLInputElement>>('searchInput');
  /** Where the focus goes when the menu closes without an action. */
  private menuOrigin: FocusTarget | null = null;
  /** A menu item was picked: its action takes care of the focus. */
  private menuActed = false;
  /** Where the focus goes once the next load is shown. */
  private focusAfterLoad: FocusTarget | null = null;
  private pictureRef: MatDialogRef<PictureDialogComponent> | null = null;

  /** The last name text this page wrote to (or took from) the URL, so typing is never overwritten by its own echo. */
  private committedQ = '';
  /** The first URL the page reads: the only one where a missing `view` means the remembered choice. */
  private firstUrl = true;
  /** The view the browser remembers (or null), so it is only written when it changes. */
  private rememberedView = readView(ACTORS_VIEW_STORAGE_KEY);
  private typingTimer: ReturnType<typeof setTimeout> | undefined;
  private leaveTimer: ReturnType<typeof setTimeout> | undefined;

  /** Every load goes through here; `switchMap` drops an older request, so the last one always wins. */
  private readonly requests = new Subject<Load>();

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      clearTimeout(this.typingTimer);
      clearTimeout(this.leaveTimer);
      this.pictureRef?.close();
    });
    this.requests
      .pipe(
        switchMap((load) =>
          this.people.browse(load.request, listOptionRequest(load.extra)).pipe(
            map((page) => ({ page, load })),
            catchError((err: unknown) => {
              this.shown.set(load);
              this.error.set(failureMessage(err, 'Could not load the actors.'));
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ page, load }) => {
        // a page past the last one (a bookmark, or actors filtered away since): go to the last page that exists
        // instead of an empty list next to a paginator that counts actors (like the library, review R68)
        if (page.items.length === 0 && page.total > 0 && page.page > 0 && page.size > 0) {
          this.go({ page: Math.ceil(page.total / page.size) - 1 }, true);
          return;
        }
        this.items.set(page.items);
        this.total.set(page.total);
        this.shown.set(load);
        this.leavingIds.set(new Set());
        this.loaded.set(true);
        this.error.set(null);
        const target = this.focusAfterLoad;
        this.focusAfterLoad = null;
        if (target) afterNextRender(() => this.focus(target), { injector: this.injector });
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
    const extra = listOptionParams(params);
    const first = this.firstUrl;
    this.firstUrl = false;
    const remembered = first && peopleViewParam(params) === null ? this.rememberedView : null;
    if (remembered !== null && remembered !== next.view) {
      next = { ...next, view: remembered };
      void this.router.navigate([], { relativeTo: this.route, queryParams: urlOf(next, extra), replaceUrl: true });
    }
    const previous = this.state();
    const previousExtra = this.extra();
    this.state.set(next);
    this.extra.set(extra);
    this.remember(next.view);
    if (next.q !== this.committedQ) {
      this.committedQ = next.q;
      this.text.set(next.q);
    }
    if (first || !samePeopleRequest(previous, next) || !sameParams(previousExtra, extra)) this.reload();
  }

  private remember(view: LibraryView): void {
    if (view === this.rememberedView) return;
    this.rememberedView = view;
    writeView(ACTORS_VIEW_STORAGE_KEY, view);
  }

  /** Loads the page the URL describes (again). */
  reload(): void {
    const state = this.state();
    this.requests.next({ state, extra: this.extra(), request: peopleRequest(state) });
  }

  /** Navigates to the current state with changes; the URL is what the page then loads. */
  private go(patch: Partial<PeopleState>, replace = false, extra = this.extra()): void {
    const next = { ...this.state(), ...patch };
    void this.router.navigate([], { relativeTo: this.route, queryParams: urlOf(next, extra), replaceUrl: replace });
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

  // --- sort, filters, view, paging ---------------------------------------------------------------------------------

  setSort(sort: PeopleSort): void {
    this.go({ sort, page: 0 });
  }

  toggleNoPicture(): void {
    this.go({ noPicture: !this.state().noPicture, page: 0 });
  }

  /** The list options changed their URL parameters (null removes one): back to the first page. */
  setOptions(change: Record<string, string | null>): void {
    const extra: Record<string, string> = { ...this.extra() };
    for (const [key, value] of Object.entries(change)) {
      if (value === null) delete extra[key];
      else extra[key] = value;
    }
    this.go({ page: 0 }, false, extra);
  }

  /** The list / card switch: into the URL (a history entry of its own) and remembered by the browser. */
  setView(view: LibraryView): void {
    this.remember(view);
    this.go({ view });
  }

  onPage(event: PageEvent): void {
    this.go({ page: event.pageIndex, size: event.pageSize });
  }

  // --- the context menu --------------------------------------------------------------------------------------------

  /** Opens the menu for an actor where the item asked (at the pointer, or below the ⋮ button or the row). */
  openMenu(item: PersonListItem, request: PersonMenuRequest): void {
    this.menuItem.set(item);
    this.menuAt.set({ x: request.x, y: request.y });
    this.menuOrigin = { id: item.person.id, source: request.source };
    this.menuActed = false;
    const trigger = this.menuTrigger();
    if (trigger.menuOpen) trigger.closeMenu();
    // the anchor moves first, so the menu opens at its new place
    afterNextRender(() => trigger.openMenu(), { injector: this.injector });
  }

  /** The menu closed: without an action the focus goes back where the menu came from. */
  protected menuClosed(): void {
    this.menuIsOpen.set(false);
    const origin = this.menuOrigin;
    if (!this.menuActed && origin) this.focus(origin);
  }

  /** Set / Change picture…: the dialog with the picture input; the page saves what it chooses. */
  openPicture(item: PersonListItem): void {
    this.menuActed = true;
    const origin = this.menuOrigin;
    const ref = this.dialog.open<PictureDialogComponent, PictureDialogData>(PictureDialogComponent, {
      data: { person: item.person },
      width: '560px',
      maxWidth: 'calc(100vw - 32px)',
      ariaLabel: pictureDialogHeading(item.person),
      autoFocus: 'first-tabbable',
      restoreFocus: false,
    });
    this.pictureRef = ref;
    let saved = false;
    ref.componentInstance.chosen.subscribe((url) => {
      ref.componentRef?.setInput('busy', true);
      ref.componentRef?.setInput('error', null);
      this.people.setPicture(item.person.id, url).subscribe({
        next: () => {
          saved = true;
          ref.close();
          this.changed(item, 'saved', item.person.pictureUrl ?? null, origin);
        },
        error: (err: unknown) => {
          ref.componentRef?.setInput('busy', false);
          ref.componentRef?.setInput('error', readableErrors(errorsOf(err), () => 'Picture URL').join(' '));
        },
      });
    });
    ref.afterClosed().subscribe(() => {
      this.pictureRef = null;
      if (!saved && origin) this.focus(origin);
    });
  }

  /** Remove picture: at once, with Undo. */
  removePicture(item: PersonListItem): void {
    this.menuActed = true;
    const origin = this.menuOrigin;
    this.people.removePicture(item.person.id).subscribe({
      next: () => this.changed(item, 'removed', item.person.pictureUrl ?? null, origin),
      error: (err: unknown) => {
        this.error.set(failureMessage(err, 'The picture could not be removed.'));
        if (origin) this.focus(origin);
      },
    });
  }

  /**
   * Ask for a picture again (step 25): clears the "left empty" mark, so the actor is a task on the Tasks page again;
   * the message offers Undo (marks it again).
   */
  clearPictureUnknown(item: PersonListItem): void {
    this.menuActed = true;
    const origin = this.menuOrigin;
    this.people.clearPictureUnknown(item.person.id).subscribe({
      next: () => {
        this.snackBar
          .open(`${item.person.name} needs a picture again.`, 'Undo', { duration: MESSAGE_MS, politeness: 'polite' })
          .onAction()
          .subscribe(() =>
            this.people.markPictureUnknown(item.person.id).subscribe({
              next: () => {
                this.focusAfterLoad = origin;
                this.reload();
              },
              error: (err: unknown) => this.error.set(failureMessage(err, 'The change could not be undone.')),
            }),
          );
        this.focusAfterLoad = origin;
        this.reload();
      },
      error: (err: unknown) => {
        this.error.set(failureMessage(err, 'The mark could not be cleared.'));
        if (origin) this.focus(origin);
      },
    });
  }

  /** The full build's extra item (Hidden): saved through the options service, then the page loads again. */
  saveOption(item: PersonListItem, option: PersonMenuOption): void {
    this.menuActed = true;
    const origin = this.menuOrigin;
    this.personOptions.save(item.person.id, option.change).subscribe({
      next: () => {
        this.focusAfterLoad = origin;
        this.reload();
      },
      error: (err: unknown) => {
        this.error.set(readableErrors(errorsOf(err)).join(' '));
        if (origin) this.focus(origin);
      },
    });
  }

  /**
   * After a picture change: the message with Undo, and the page loads again; with No picture yet on, a row that has a
   * picture now first slides out (the message says so) and the focus goes to the search.
   */
  private changed(
    item: PersonListItem,
    how: 'saved' | 'removed',
    previous: string | null,
    origin: FocusTarget | null,
  ): void {
    const leaves = how === 'saved' && this.state().noPicture;
    const message = `Picture of ${item.person.name} ${how}` + (leaves ? '. It left the No picture yet list.' : '');
    this.snackBar
      .open(message, 'Undo', { duration: MESSAGE_MS, politeness: 'polite' })
      .onAction()
      .subscribe(() => this.undo(item, previous, origin));
    if (leaves) {
      this.leavingIds.update((ids) => new Set([...ids, item.person.id]));
      this.focusSearch();
      clearTimeout(this.leaveTimer);
      this.leaveTimer = setTimeout(() => this.reload(), prefersReducedMotion() ? 0 : LEAVE_MS);
      return;
    }
    this.focusAfterLoad = origin;
    this.reload();
  }

  /**
   * Undo puts the previous URL back, or removes the new one, through the same two endpoints; the focus then goes back
   * to the row (or the search, when it is not listed).
   */
  private undo(item: PersonListItem, previous: string | null, origin: FocusTarget | null): void {
    const call: Observable<unknown> =
      previous === null ? this.people.removePicture(item.person.id) : this.people.setPicture(item.person.id, previous);
    call.subscribe({
      next: () => {
        this.focusAfterLoad = origin;
        this.reload();
      },
      error: (err: unknown) => this.error.set(failureMessage(err, 'The change could not be undone.')),
    });
  }

  /** The actor's ⋮ button or row, or the search when the row is gone. */
  private focus(target: FocusTarget): void {
    const row = this.host.nativeElement.querySelector(`.person[data-id="${CSS.escape(target.id)}"]`);
    const el = row?.querySelector<HTMLElement>(target.source === 'button' ? '.more' : '.person-link');
    if (el) el.focus();
    else this.focusSearch();
  }

  private focusSearch(): void {
    this.searchInput()?.nativeElement.focus();
  }

  // --- display -----------------------------------------------------------------------------------------------------

  /** "hidden" in the full build while Only hidden is on, so the texts read "7 hidden actors"; null otherwise. */
  private readonly word = computed(() => listOptionWord(this.shown().extra));

  /**
   * The count beside the heading (a polite live region): "214 actors", "12 actors without a picture" (full build with
   * Only hidden: "7 hidden actors", "2 hidden actors without a picture").
   */
  protected readonly countText = computed(() => {
    if (!this.loaded()) return '';
    const n = this.total();
    const actor = this.word() ? `${this.word()} actor` : 'actor';
    const actors = n === 1 ? `1 ${actor}` : `${n} ${actor}s`;
    return this.shown().state.noPicture ? `${actors} without a picture` : actors;
  });

  /** What the page says when nothing is listed. */
  protected readonly emptyText = computed(() => {
    const s = this.shown().state;
    const word = this.word();
    const actor = word ? `${word} actor` : 'actor';
    const q = s.q.trim();
    if (q) return `No ${actor} matches "${q}".`;
    if (s.noPicture) return `Every ${actor} has a picture.`;
    if (word) return `No ${actor}s.`;
    return 'No actors yet. Add them to an entry from TMDB or by hand on the entry page.';
  });

  /** The name text the shown results were filtered by (their highlight). */
  protected readonly shownQ = computed(() => this.shown().state.q.trim());
}

/** The URL of a state with the list options' parameters. */
function urlOf(state: PeopleState, extra: Readonly<Record<string, string>>): Record<string, string> {
  return { ...extra, ...toPeopleParams(state) };
}

function sameParams(a: Readonly<Record<string, string>>, b: Readonly<Record<string, string>>): boolean {
  const keys = Object.keys(a);
  return keys.length === Object.keys(b).length && keys.every((k) => a[k] === b[k]);
}

/** What makes the results a new block: everything but the name text (and, for `leaving`, the view). */
function blockKey(state: PeopleState, extra: Readonly<Record<string, string>>, view: LibraryView | null = null): string {
  const options = Object.keys(extra)
    .sort()
    .map((k) => `${k}=${extra[k]}`)
    .join('&');
  return `${state.sort}|${state.noPicture}|${state.page}|${state.size}|${options}|${view ?? ''}`;
}
