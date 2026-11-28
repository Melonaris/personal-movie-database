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
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, ParamMap, Router } from '@angular/router';
import { CollectionCardComponent, CollectionMenuRequest } from '../../components/collection-card/collection-card.component';
import { CollectionDialogComponent, collectionDialogConfig } from '../../components/collection-dialog/collection-dialog.component';
import {
  CollectionListOptionsComponent,
  LIST_OPTIONS_OFFERED,
} from '../../components/collection-list-options/collection-list-options.component';
import {
  CollectionPickDialogComponent,
  CollectionPickResult,
  collectionPickDialogConfig,
} from '../../components/collection-pick-dialog/collection-pick-dialog.component';
import { SortSelectComponent, SortSelectOption } from '../../components/sort-select/sort-select.component';
import { Collection, CollectionUpdateRequest } from '../../models/collection.model';
import type { AddDialogData, AddPage, AddResult } from '../../dialogs/add/add.page';
import { CollectionService } from '../../services/collection.service';
import { RankingOverlayService } from '../../services/ranking-overlay.service';
import { failureMessage, fieldErrorsOf } from '../../utils/api-error';
import { deleteCollectionMessage, descendantIds, parentsLine, strayEntriesMessage } from '../../utils/collection-graph';
import { filterListOptions, listOptionParams } from '../../utils/collection-list-options';
import {
  CollectionsShow,
  CollectionsSort,
  CollectionsState,
  DEFAULT_COLLECTIONS_STATE,
  MAX_COLLECTION_TEXT,
  collectionCountText,
  parseCollectionsParams,
  toCollectionsParams,
  visibleCollections,
} from '../../utils/collections-query';

/** How long the name input waits after the last keystroke before it filters the list (the other list pages'). */
export const SEARCH_DELAY_MS = 300;

/** How long a message with Undo stays. */
const MESSAGE_MS = 15000;

/** Where the focus goes back to after the menu or a change: a card's ⋮ button or its link. */
interface FocusTarget {
  id: string;
  source: CollectionMenuRequest['source'];
}

const SHOW_OPTIONS: SortSelectOption<CollectionsShow>[] = [
  { value: 'all', label: 'All' },
  { value: 'top', label: 'Top level' },
];

const SORT_OPTIONS: SortSelectOption<CollectionsSort>[] = [
  { value: 'name', label: 'By name' },
  { value: 'members', label: 'Most members' },
];

/**
 * The Collections page (docs/plan.md → Feature 20): the Genres page's layout for the user's own collections, from
 * More. One `GET /api/collections` lists every collection the session sees; search, **Show** (All / Top level) and
 * the sort run in the browser, the state lives in the URL (`utils/collections-query`; defaults not written). A card
 * opens the collection's page; its menu (⋮, right-click, menu key) offers Edit…, Add to collection… (another
 * parent) and Delete…; the full build adds the Only hidden chip (`collection-list-options`). The dialogs only emit;
 * this page makes the calls and loads the list again after each change (a delete may delete parents too).
 * **+ New collection** and the menu's **New sub-collection…** open the add wizard at its New collection step (step
 * 28.10; the latter with the card as the parent): a new collection shows in the list with a message, the entries of
 * one closed before Create are named, and a run's new eligible entries get one ranking overlay.
 */
@Component({
  selector: 'app-collections-page',
  imports: [
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatMenuModule,
    CollectionCardComponent,
    CollectionListOptionsComponent,
    SortSelectComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collections.page.html',
  styleUrl: './collections.page.scss',
})
export class CollectionsPage {
  private readonly collections = inject(CollectionService);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  private readonly rankingOverlay = inject(RankingOverlayService);

  /** The state the URL describes. */
  readonly state = signal<CollectionsState>(DEFAULT_COLLECTIONS_STATE);
  protected readonly showOptions = SHOW_OPTIONS;
  protected readonly sortOptions = SORT_OPTIONS;
  /** Whether the list options draw anything (the full build). */
  protected readonly optionsOffered = LIST_OPTIONS_OFFERED;
  protected readonly maxText = MAX_COLLECTION_TEXT;
  /** The name input's text: ahead of the URL while the user types. */
  readonly text = signal('');
  /** Every collection the session sees. */
  readonly items = signal<Collection[]>([]);
  /** The list options the URL carries (the full build's Only hidden). */
  protected readonly optionParams = signal<Record<string, string>>({});
  /** What the options leave in view, then Show, the name text and the sort on top. */
  protected readonly optioned = computed(() => filterListOptions(this.items(), this.optionParams()));
  protected readonly shown = computed(() => visibleCollections(this.optioned(), this.state()));
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);

  protected readonly countText = computed(() =>
    this.loaded() ? collectionCountText(this.shown().length, this.state().q.trim() !== '') : '',
  );
  protected readonly emptyText = computed(() => {
    const q = this.state().q.trim();
    if (q) return `No collection matches "${q}".`;
    if (this.items().length === 0) {
      return 'No collections yet. Start one with New collection, for example a film series or a mood like Comfort watches.';
    }
    return 'Nothing matches these options.';
  });

  /** The collection whose menu is open, and where the menu opens (viewport coordinates). */
  protected readonly menuItem = signal<Collection | null>(null);
  protected readonly menuAt = signal({ x: 0, y: 0 });
  protected readonly menuLabel = computed(() => {
    const item = this.menuItem();
    return item ? `Actions for ${item.name}` : '';
  });
  protected readonly menuTrigger = viewChild.required(MatMenuTrigger);
  protected readonly menuIsOpen = signal(false);
  protected readonly searchInput = viewChild<ElementRef<HTMLInputElement>>('searchInput');
  private menuOrigin: FocusTarget | null = null;
  private menuActed = false;

  /** The last name text this page wrote to (or took from) the URL, so typing is never overwritten by its own echo. */
  private committedQ = '';
  private typingTimer: ReturnType<typeof setTimeout> | undefined;
  /** The add wizard while it is open (read-only for the specs), and while its chunk loads. */
  private addRef: MatDialogRef<AddPage, AddResult> | null = null;
  get addDialog(): MatDialogRef<AddPage, AddResult> | null {
    return this.addRef;
  }
  private opening = false;
  private destroyed = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      clearTimeout(this.typingTimer);
      this.destroyed = true;
    });
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((params) => this.applyUrl(params));
    this.reload();
  }

  /** Takes over a state from the URL; nothing is loaded again (the browser filters). */
  private applyUrl(params: ParamMap): void {
    const next = parseCollectionsParams(params);
    this.optionParams.set(listOptionParams(params));
    this.state.set(next);
    if (next.q !== this.committedQ) {
      this.committedQ = next.q;
      this.text.set(next.q);
    }
  }

  /** Loads the list (again); `focusAfter` is where the focus goes once it is shown. */
  reload(focusAfter: FocusTarget | 'search' | null = null): void {
    this.collections.list().subscribe({
      next: (items) => {
        this.items.set(items);
        this.loaded.set(true);
        this.error.set(null);
        if (focusAfter) afterNextRender(() => this.focus(focusAfter), { injector: this.injector });
      },
      error: (err: unknown) => this.error.set(failureMessage(err, 'Could not load the collections.')),
    });
  }

  /** Navigates to the state with changes; the URL is what the page then shows. */
  private go(patch: Partial<CollectionsState>, replace = false): void {
    const next = { ...this.state(), ...patch };
    this.navigate({ ...toCollectionsParams(next), ...this.optionParams() }, replace);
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
    this.navigate({ ...toCollectionsParams(this.state()), ...params }, false);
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

  setShow(show: CollectionsShow): void {
    this.go({ show });
  }

  setSort(sort: CollectionsSort): void {
    this.go({ sort });
  }

  // --- the card menu -----------------------------------------------------------------------------------------------

  /** Opens the menu for a card where the card asked (at the pointer, or below its link or ⋮ button). */
  protected openMenu(item: Collection, request: CollectionMenuRequest): void {
    this.menuItem.set(item);
    this.menuAt.set({ x: request.x, y: request.y });
    this.menuOrigin = { id: item.id, source: request.source };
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

  /** Edit…: the dialog emits the changed fields, this page saves them and shows the server's errors in the dialog. */
  protected edit(): void {
    const item = this.menuItem();
    if (!item) return;
    this.menuActed = true;
    const origin = this.menuOrigin;
    const ref = this.dialog.open(CollectionDialogComponent, collectionDialogConfig({ collection: item, collections: this.items() }));
    let saved = false;
    ref.componentInstance.saved.subscribe((changes: CollectionUpdateRequest) => {
      ref.componentRef?.setInput('busy', true);
      ref.componentRef?.setInput('errors', {});
      this.collections.update(item.id, changes).subscribe({
        next: () => {
          saved = true;
          ref.close();
          this.reload(origin);
        },
        error: (err: unknown) => {
          ref.componentRef?.setInput('busy', false);
          ref.componentRef?.setInput(
            'errors',
            fieldErrorsOf(err) ?? { name: failureMessage(err, 'The collection could not be saved.') },
          );
        },
      });
    });
    ref.afterClosed().subscribe(() => {
      if (!saved && origin) this.focus(origin);
    });
  }

  /** Add to collection…: a parent for this one (itself, its descendants and its parents are not offered). */
  protected addToCollection(): void {
    const item = this.menuItem();
    if (!item) return;
    this.menuActed = true;
    const origin = this.menuOrigin;
    const exclude = [item.id, ...descendantIds(this.items(), item.id), ...item.parentIds];
    const ref = this.dialog.open<CollectionPickDialogComponent, unknown, CollectionPickResult>(
      CollectionPickDialogComponent,
      collectionPickDialogConfig({
        name: item.name,
        subject: { kind: 'collection', item },
        collections: this.items(),
        exclude,
      }),
    );
    ref.afterClosed().subscribe((result) => {
      if (!result) {
        if (origin) this.focus(origin);
        return;
      }
      if (result.kind === 'existing') this.addToExisting(item, result.collection, origin);
      else this.addToNew(item, result, origin);
    });
  }

  private addToExisting(item: Collection, parent: Collection, origin: FocusTarget | null): void {
    this.collections.addChild(parent.id, item.id).subscribe({
      next: () => {
        this.undoable(`Added "${item.name}" to ${parent.name}.`, () => this.collections.removeChild(parent.id, item.id), origin);
        this.reload(origin);
      },
      error: (err: unknown) => this.fail(err, 'The collection could not be added.', origin),
    });
  }

  private addToNew(
    item: Collection,
    result: { name: string; properties: Record<string, unknown> },
    origin: FocusTarget | null,
  ): void {
    this.collections.create({ ...result.properties, name: result.name, childIds: [item.id] }).subscribe({
      next: (created) => {
        this.undoable(`Added "${item.name}" to the new collection "${created.name}".`, () => this.collections.remove(created.id), origin);
        this.reload(origin);
      },
      error: (err: unknown) => this.fail(err, 'The collection could not be created.', origin),
    });
  }

  /** New sub-collection…: the add wizard's New collection step with this card as the parent (its flag preset). */
  protected newSubCollection(): void {
    const item = this.menuItem();
    if (!item) return;
    this.menuActed = true;
    this.openWizard({ start: 'collection', parent: item }, this.menuOrigin);
  }

  /** + New collection: the add wizard's New collection step. */
  newCollection(): void {
    this.openWizard({ start: 'collection' }, null);
  }

  /**
   * Opens the add wizard (its own chunk, loaded on demand). However it closes, what it did is handed over: a run's new
   * eligible entries get one ranking overlay; a new collection is shown with "Created "Phase 1"." and its card takes
   * the focus; new entries of a collection that was not created are named. Nothing done: the focus goes back to the
   * opener (the button, by the dialog; a card, by this page).
   */
  private openWizard(data: AddDialogData, origin: FocusTarget | null): void {
    if (this.addRef || this.opening) return;
    this.opening = true;
    void import('../../dialogs/add/add.page').then(({ AddPage }) => {
      this.opening = false;
      if (this.destroyed) return;
      const ref = this.dialog.open<AddPage, AddDialogData, AddResult>(AddPage, {
        panelClass: 'add-dialog',
        width: '960px',
        maxWidth: '95vw',
        data,
        autoFocus: 'input[name="name"]',
        restoreFocus: origin === null,
      });
      this.addRef = ref;
      const wizard = ref.componentInstance;
      ref.afterClosed().subscribe((closed) => {
        this.addRef = null;
        const result = closed ?? wizard.outcome();
        if (result?.rankingRun) {
          void this.rankingOverlay.openForNewEntries(result.rankingRun.entryIds, result.rankingRun.before);
        }
        if (this.destroyed) return;
        if (!result) {
          if (origin) this.focus(origin);
          return;
        }
        const message = result.collection
          ? `Created "${result.collection.name}".`
          : result.strayEntries
            ? strayEntriesMessage(result.strayEntries)
            : null;
        if (message) this.snackBar.open(message, undefined, { duration: MESSAGE_MS, politeness: 'polite' });
        this.reload(result.collection ? { id: result.collection.id, source: 'row' } : (origin ?? 'search'));
      });
    });
  }

  /** Delete…: after the confirmation (what stays, which parents go too, that it can't be undone). */
  protected remove(): void {
    const item = this.menuItem();
    if (!item) return;
    this.menuActed = true;
    const origin = this.menuOrigin;
    if (!window.confirm(deleteCollectionMessage(this.items(), item))) {
      if (origin) this.focus(origin);
      return;
    }
    this.collections.remove(item.id).subscribe({
      next: () => {
        this.snackBar.open(`Deleted "${item.name}".`, undefined, { duration: MESSAGE_MS, politeness: 'polite' });
        // a delete may delete parents too: the list is loaded again
        this.reload('search');
      },
      error: (err: unknown) => this.fail(err, 'The collection could not be deleted.', origin),
    });
  }

  /** A message with Undo; Undo makes the opposite call and loads the list again. */
  private undoable(message: string, undo: () => ReturnType<CollectionService['remove']>, origin: FocusTarget | null): void {
    this.snackBar
      .open(message, 'Undo', { duration: MESSAGE_MS, politeness: 'polite' })
      .onAction()
      .subscribe(() =>
        undo().subscribe({
          next: () => this.reload(origin),
          error: (err: unknown) => this.error.set(failureMessage(err, 'The change could not be undone.')),
        }),
      );
  }

  private fail(err: unknown, fallback: string, origin: FocusTarget | null): void {
    this.error.set(failureMessage(err, fallback));
    if (origin) this.focus(origin);
  }

  /** The card's ⋮ button or its link; the search field when the card is gone. */
  private focus(target: FocusTarget | 'search'): void {
    if (target !== 'search') {
      const card = this.host.nativeElement.querySelector(`.collection[data-id="${CSS.escape(target.id)}"]`);
      const el = card?.querySelector<HTMLElement>(target.source === 'button' ? '.more' : '.collection-link');
      if (el) {
        el.focus();
        return;
      }
    }
    this.searchInput()?.nativeElement.focus();
  }

  /** The parents line of a card. */
  protected parentsLineOf(item: Collection): string {
    return parentsLine(this.items(), item);
  }
}
