import { HttpErrorResponse } from '@angular/common/http';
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
import { MatDividerModule } from '@angular/material/divider';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule, MatMenuTrigger } from '@angular/material/menu';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Observable, catchError, combineLatest, forkJoin, map, of, throwError } from 'rxjs';
import { CollectionCardComponent, CollectionMenuRequest } from '../../components/collection-card/collection-card.component';
import { CollectionDialogComponent, collectionDialogConfig } from '../../components/collection-dialog/collection-dialog.component';
import { CollectionHeaderComponent } from '../../components/collection-header/collection-header.component';
import {
  CollectionPickDialogComponent,
  CollectionPickResult,
  collectionPickDialogConfig,
} from '../../components/collection-pick-dialog/collection-pick-dialog.component';
import { LibraryItemComponent, LibraryMenuRequest } from '../../components/library-item/library-item.component';
import { ProgressDialogComponent, ProgressDialogData } from '../../components/progress-dialog/progress-dialog.component';
import { SegmentedControlComponent, SegmentedOption } from '../../components/segmented-control/segmented-control.component';
import { Collection, CollectionDetail, CollectionUpdateRequest } from '../../models/collection.model';
import { Entry } from '../../models/entry.model';
import type { AddDialogData, AddPage, AddResult } from '../../dialogs/add/add.page';
import { CollectionService } from '../../services/collection.service';
import { EntryCollectionsService } from '../../services/entry-collections.service';
import { QuickActionsService, QuickResult, RunningWatch } from '../../services/quick-actions.service';
import { RankingOverlayService } from '../../services/ranking-overlay.service';
import { failureMessage, fieldErrorsOf } from '../../utils/api-error';
import {
  deleteCollectionMessage,
  descendantIds,
  emptiedByRemoval,
  lastMemberQuestion,
  strayEntriesMessage,
  validTrail,
} from '../../utils/collection-graph';
import {
  COLLECTION_PAGE_SIZES,
  COLLECTION_VIEW_STORAGE_KEY,
  CollectionShow,
  CollectionState,
  emptyCollectionText,
  entriesRequest,
  parseCollectionParams,
  showsCollections,
  showsEntries,
  toCollectionParams,
} from '../../utils/collection-query';
import { VIEW_OPTIONS, LibraryView } from '../../utils/library-query';
import { Position, QuickAction, nextEpisode, nextSeason, quickActions } from '../../utils/quick-actions';
import { readView, writeView } from '../../utils/view-storage';

/** How long a message with Undo stays. */
const MESSAGE_MS = 15000;

/** Where the focus goes back to after a menu, a dialog or a change. */
type FocusTarget =
  | { kind: 'header' }
  | { kind: 'title' }
  | { kind: 'add' }
  | { kind: 'child' | 'entry'; id: string; source: 'button' | 'row' };

/** What the one menu is open for: a sub-collection's card, or an entry's row. */
type MenuTarget = { kind: 'child'; collection: Collection } | { kind: 'entry'; entry: Entry; actions: QuickAction[] };

/** What happens once the page has loaded again after a change. */
interface AfterChange {
  message?: string;
  undo?: () => Observable<unknown>;
  focus?: FocusTarget;
}

/**
 * One collection's page (docs/plan.md → Feature 20 "Collection page"). The flat `GET /api/collections` list (the
 * breadcrumb, the delete and last-member texts, the pickers) and `GET /api/collections/{id}` load together; the direct
 * entries come from `GET /api/collections/{id}/entries` by the Show filter, the type and the page. A collection that
 * is unknown, deleted or not there for the session shows one text ("This collection does not exist."). The state
 * lives in the URL (`utils/collection-query`); the breadcrumb is built from `via`, checked against the list.
 * Sub-collections and entries have one menu (the entry rows: the library's quick actions, a divider, Remove from this
 * collection). The dialogs only emit; this page makes the calls and loads again after each change. A change that
 * leaves this collection empty deletes it (the server's rule, told in the confirmation first): the page then goes to
 * the trail's last collection that still exists, else `/collections`. **+ Add entries** opens the add wizard at its
 * Fill step for this collection (`add=1` in the URL, the library's pattern; every add is saved at once, closing loads
 * the page again and focuses Add entries, or leaves when removing the last member deleted it); the header's **New
 * sub-collection** opens it at the New collection step with this one as the parent (step 28.10). A run's new eligible
 * entries get one ranking overlay when the wizard closes.
 */
@Component({
  selector: 'app-collection-page',
  imports: [
    MatButtonModule,
    MatDividerModule,
    MatIconModule,
    MatMenuModule,
    MatPaginatorModule,
    RouterLink,
    CollectionCardComponent,
    CollectionHeaderComponent,
    LibraryItemComponent,
    SegmentedControlComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './collection.page.html',
  styleUrl: './collection.page.scss',
})
export class CollectionPage {
  private readonly collections = inject(CollectionService);
  private readonly quick = inject(QuickActionsService);
  private readonly entryCollections = inject(EntryCollectionsService);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  private readonly rankingOverlay = inject(RankingOverlayService);

  readonly id = signal('');
  readonly state = signal<CollectionState>(parseCollectionParams({ get: () => null }));
  /** Every collection the session sees (flat). */
  readonly all = signal<Collection[]>([]);
  readonly detail = signal<CollectionDetail | null>(null);
  readonly notFound = signal(false);
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);
  readonly entries = signal<Entry[]>([]);
  readonly total = signal(0);
  readonly entriesLoaded = signal(false);

  protected readonly pageSizes = COLLECTION_PAGE_SIZES;
  protected readonly viewOptions: SegmentedOption<LibraryView>[] = VIEW_OPTIONS;

  protected readonly collection = computed(() => this.detail()?.collection ?? null);
  protected readonly children = computed(() => this.detail()?.children ?? []);
  /** The Show choice in effect: Collections needs sub-collections. */
  protected readonly show = computed<CollectionShow>(() =>
    this.state().show === 'collections' && this.children().length === 0 ? 'all' : this.state().show,
  );
  protected readonly showOptions = computed<SegmentedOption<CollectionShow>[]>(() => [
    { value: 'all', label: 'All' },
    { value: 'collections', label: 'Collections', present: this.children().length > 0 },
    { value: 'entries', label: 'Entries' },
    { value: 'movies', label: 'Movies' },
    { value: 'series', label: 'Series' },
  ]);
  protected readonly listCollections = computed(() => showsCollections(this.show()) && this.children().length > 0);
  protected readonly listEntries = computed(() => {
    if (!showsEntries(this.show())) return false;
    // All with sub-collections and no direct entry: no empty Entries block
    return !(this.show() === 'all' && this.children().length > 0 && this.entriesLoaded() && this.total() === 0);
  });
  protected readonly emptyText = computed(() => emptyCollectionText(this.show(), this.collection()?.name ?? ''));

  /** The breadcrumb's steps before this collection: `via` checked against the list. */
  protected readonly trail = computed(() => validTrail(this.all(), this.state().via, this.id()));
  protected readonly crumbs = computed(() => {
    const trail = this.trail();
    return trail.flatMap((stepId, index) => {
      const step = this.all().find((c) => c.id === stepId);
      return step ? [{ id: step.id, name: step.name, via: trail.slice(0, index).join(',') }] : [];
    });
  });
  /** The `via` of a child card: the trail and this collection. */
  protected readonly childVia = computed(() => [...this.trail(), this.id()]);

  /** What the one menu is for, and where it opens (viewport coordinates). */
  protected readonly menuTarget = signal<MenuTarget | null>(null);
  protected readonly menuAt = signal({ x: 0, y: 0 });
  protected readonly menuIsOpen = signal(false);
  protected readonly menuLabel = computed(() => {
    const t = this.menuTarget();
    if (!t) return '';
    return `Actions for ${t.kind === 'child' ? t.collection.name : t.entry.title}`;
  });
  protected readonly menuTrigger = viewChild.required(MatMenuTrigger);
  private menuRunning: RunningWatch | null = null;
  protected menuOrigin: FocusTarget | null = null;
  private menuActed = false;

  private rememberedView = readView(COLLECTION_VIEW_STORAGE_KEY);
  /** Bumped by every load, so an answer to an older one is dropped. */
  private loadToken = 0;
  private entriesToken = 0;
  /** The add wizard while it is open (read-only for the specs), and while its chunk loads. */
  private addRef: MatDialogRef<AddPage, AddResult> | null = null;
  get addDialog(): MatDialogRef<AddPage, AddResult> | null {
    return this.addRef;
  }
  private opening = false;
  private destroyed = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    combineLatest([this.route.paramMap, this.route.queryParamMap])
      .pipe(takeUntilDestroyed())
      .subscribe(([params, query]) => {
        const next = parseCollectionParams(query, this.rememberedView ?? 'list');
        const previous = this.state();
        const id = params.get('id') ?? '';
        const idChanged = id !== this.id();
        this.state.set(next);
        this.id.set(id);
        if (idChanged) {
          this.detail.set(null);
          this.notFound.set(false);
          this.loaded.set(false);
          this.entries.set([]);
          this.total.set(0);
          this.entriesLoaded.set(false);
          this.reload({ focus: { kind: 'title' } });
        } else if (this.loaded() && this.entriesChanged(previous, next)) {
          this.loadEntries();
        }
        this.syncAddDialog();
      });
  }

  private entriesChanged(a: CollectionState, b: CollectionState): boolean {
    return a.show !== b.show || a.page !== b.page || a.size !== b.size;
  }

  // --- loading -----------------------------------------------------------------------------------------------------

  /**
   * Loads the list, the collection and its entries (again). A collection that is gone after a change leaves for the
   * trail; one that never loaded is "does not exist". `after` runs once the page shows the new state.
   */
  reload(after: AfterChange = {}): void {
    const token = ++this.loadToken;
    const id = this.id();
    const hadIt = this.detail()?.collection.id === id;
    const oldTrail = this.trail();
    forkJoin({
      list: this.collections.list(),
      detail: this.collections.get(id).pipe(
        map((d): CollectionDetail | null => d),
        catchError((err: unknown) => (err instanceof HttpErrorResponse && err.status === 404 ? of(null) : throwError(() => err))),
      ),
    }).subscribe({
      next: ({ list, detail }) => {
        if (token !== this.loadToken) return;
        this.error.set(null);
        if (!detail) {
          this.all.set(list);
          if (hadIt && after.message) this.leave(oldTrail, list, after.message);
          else this.notFound.set(true);
          this.loaded.set(true);
          return;
        }
        this.all.set(list);
        this.detail.set(detail);
        this.loaded.set(true);
        this.syncAddDialog();
        this.afterChange({ message: after.message, undo: after.undo });
        this.loadEntries({ focus: after.focus });
      },
      error: (err: unknown) => {
        if (token !== this.loadToken) return;
        this.loaded.set(true);
        this.error.set(failureMessage(err, 'Could not load the collection.'));
      },
    });
  }

  /** Loads the entries the state asks for; Show Collections lists none. */
  loadEntries(after: AfterChange = {}): void {
    if (!showsEntries(this.show())) {
      this.entries.set([]);
      this.total.set(0);
      this.entriesLoaded.set(true);
      this.afterChange(after);
      return;
    }
    const token = ++this.entriesToken;
    this.collections.entries(this.id(), entriesRequest({ ...this.state(), show: this.show() })).subscribe({
      next: (page) => {
        if (token !== this.entriesToken) return;
        const state = this.state();
        if (page.items.length === 0 && state.page > 0 && page.total > 0) {
          // the last entry of the last page was taken out: back to the new last page
          void this.router.navigate([], {
            relativeTo: this.route,
            queryParams: toCollectionParams({ ...state, page: Math.ceil(page.total / state.size) - 1 }),
            replaceUrl: true,
          });
          return;
        }
        this.entries.set(page.items);
        this.total.set(page.total);
        this.entriesLoaded.set(true);
        this.afterChange(after);
      },
      error: (err: unknown) => {
        if (token === this.entriesToken) this.error.set(failureMessage(err, 'Could not load the entries.'));
      },
    });
  }

  /** The message with Undo, then the focus, once the page shows the changed state. */
  private afterChange(after: AfterChange): void {
    if (after.message) {
      const ref = this.snackBar.open(after.message, after.undo ? 'Undo' : undefined, {
        duration: MESSAGE_MS,
        politeness: 'polite',
      });
      const undo = after.undo;
      if (undo) {
        ref.onAction().subscribe(() =>
          undo().subscribe({
            next: () => this.reload({ focus: after.focus }),
            error: (err: unknown) => this.error.set(failureMessage(err, 'The change could not be undone.')),
          }),
        );
      }
    }
    if (after.focus) {
      const target = after.focus;
      afterNextRender(() => this.focus(target), { injector: this.injector });
    }
  }

  /** This collection is gone: to the last collection of the trail that still exists, else all collections. */
  private leave(oldTrail: readonly string[], list: readonly Collection[], message: string): void {
    this.snackBar.open(message, undefined, { duration: MESSAGE_MS, politeness: 'polite' });
    let index = oldTrail.length - 1;
    while (index >= 0 && !list.some((c) => c.id === oldTrail[index])) index--;
    if (index < 0) {
      void this.router.navigate(['/collections']);
      return;
    }
    const via = oldTrail.slice(0, index);
    void this.router.navigate(['/collections', oldTrail[index]], { queryParams: via.length > 0 ? { via: via.join(',') } : {} });
  }

  // --- the URL -----------------------------------------------------------------------------------------------------

  private go(patch: Partial<CollectionState>, replace = false): void {
    const next = { ...this.state(), ...patch };
    void this.router.navigate([], { relativeTo: this.route, queryParams: toCollectionParams(next), replaceUrl: replace });
  }

  setShow(show: CollectionShow): void {
    this.go({ show, page: 0 });
  }

  setView(view: LibraryView): void {
    if (view !== this.rememberedView) {
      this.rememberedView = view;
      writeView(COLLECTION_VIEW_STORAGE_KEY, view);
    }
    this.go({ view });
  }

  onPage(event: PageEvent): void {
    this.go({ page: event.pageIndex, size: event.pageSize });
  }

  // --- the menus -----------------------------------------------------------------------------------------------------

  /** A sub-collection card asked for its menu. */
  protected openChildMenu(collection: Collection, request: CollectionMenuRequest): void {
    this.open({ kind: 'child', collection }, request, { kind: 'child', id: collection.id, source: request.source });
  }

  /**
   * An entry's row asked for its menu. A series being watched first reads its running watchthrough and seasons (which
   * items exist depends on them), like the library.
   */
  protected openEntryMenu(entry: Entry, request: LibraryMenuRequest): void {
    const origin: FocusTarget = { kind: 'entry', id: entry.id, source: request.source };
    const show = (running: RunningWatch | null) => {
      this.menuRunning = running;
      this.open({ kind: 'entry', entry, actions: quickActions(entry, running) }, request, origin);
    };
    if (entry.type !== 'SERIES' || entry.watchthroughStatus !== 'IN_PROGRESS') {
      show(null);
      return;
    }
    this.quick.running(entry.id).subscribe({
      next: (running) => {
        if (running) show(running);
        else this.loadEntries({ focus: origin });
      },
      error: (err: unknown) => {
        this.error.set(failureMessage(err, `Could not load the actions for ${entry.title}.`));
        this.focus(origin);
      },
    });
  }

  private open(target: MenuTarget, request: { x: number; y: number }, origin: FocusTarget): void {
    if (target.kind === 'child') this.menuRunning = null;
    this.menuTarget.set(target);
    this.menuAt.set({ x: request.x, y: request.y });
    this.menuOrigin = origin;
    this.menuActed = false;
    const trigger = this.menuTrigger();
    if (trigger.menuOpen) trigger.closeMenu();
    // the anchor moves first, so the menu opens at its new place
    afterNextRender(() => trigger.openMenu(), { injector: this.injector });
  }

  /** The menu closed: without an action the focus goes back where it came from. */
  protected menuClosed(): void {
    this.menuIsOpen.set(false);
    const origin = this.menuOrigin;
    if (!this.menuActed && origin) this.focus(origin);
  }

  // --- a sub-collection's actions and the header's ----------------------------------------------------------------

  /** Edit… (a card's menu, or the header's Edit): the dialog emits the changed fields, this page saves them. */
  protected edit(item: Collection, origin: FocusTarget): void {
    this.menuActed = true;
    const ref = this.dialog.open(CollectionDialogComponent, collectionDialogConfig({ collection: item, collections: this.all() }));
    let saved = false;
    ref.componentInstance.saved.subscribe((changes: CollectionUpdateRequest) => {
      ref.componentRef?.setInput('busy', true);
      ref.componentRef?.setInput('errors', {});
      this.collections.update(item.id, changes).subscribe({
        next: () => {
          saved = true;
          ref.close();
          this.reload({ focus: origin });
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
      if (!saved) this.focus(origin);
    });
  }

  /** Add to collection…: a parent for `item` (itself, its descendants and its parents are not offered). */
  protected addToCollection(item: Collection, origin: FocusTarget): void {
    this.menuActed = true;
    const exclude = [item.id, ...descendantIds(this.all(), item.id), ...item.parentIds];
    const ref = this.dialog.open<CollectionPickDialogComponent, unknown, CollectionPickResult>(
      CollectionPickDialogComponent,
      collectionPickDialogConfig({
        name: item.name,
        subject: { kind: 'collection', item },
        collections: this.all(),
        exclude,
      }),
    );
    ref.afterClosed().subscribe((result) => {
      if (!result) {
        this.focus(origin);
        return;
      }
      if (result.kind === 'existing') {
        const parent = result.collection;
        this.collections.addChild(parent.id, item.id).subscribe({
          next: () =>
            this.reload({
              message: `Added "${item.name}" to ${parent.name}.`,
              undo: () => this.collections.removeChild(parent.id, item.id),
              focus: origin,
            }),
          error: (err: unknown) => this.fail(err, 'The collection could not be added.', origin),
        });
      } else {
        this.collections.create({ ...result.properties, name: result.name, childIds: [item.id] }).subscribe({
          next: (created) =>
            this.reload({
              message: `Added "${item.name}" to the new collection "${created.name}".`,
              undo: () => this.collections.remove(created.id),
              focus: origin,
            }),
          error: (err: unknown) => this.fail(err, 'The collection could not be created.', origin),
        });
      }
    });
  }

  /**
   * Delete… after the confirmation (what stays, which parents go too, that it can't be undone). Deleting this
   * collection, or a sub-collection that is its only member, deletes this one: the page leaves.
   */
  protected deleteCollection(item: Collection, origin: FocusTarget): void {
    this.menuActed = true;
    if (!window.confirm(deleteCollectionMessage(this.all(), item))) {
      this.focus(origin);
      return;
    }
    this.collections.remove(item.id).subscribe({
      next: () => this.reload({ message: `Deleted "${item.name}".`, focus: { kind: 'title' } }),
      error: (err: unknown) => this.fail(err, 'The collection could not be deleted.', origin),
    });
  }

  /** Remove from this collection (a sub-collection's link): Undo, or the last-member confirmation first. */
  protected removeChild(item: Collection): void {
    this.menuActed = true;
    const here = this.collection();
    if (!here) return;
    const origin: FocusTarget = { kind: 'title' };
    const emptied = emptiedByRemoval(this.all(), here.id);
    if (emptied.length > 0 && !window.confirm(lastMemberQuestion(item.name, emptied))) {
      this.focus(this.menuOrigin ?? origin);
      return;
    }
    this.collections.removeChild(here.id, item.id).subscribe({
      next: () =>
        this.reload({
          message: `Removed "${item.name}" from ${here.name}.${emptied.length > 0 ? ` ${here.name} was deleted.` : ''}`,
          undo: emptied.length > 0 ? undefined : () => this.collections.addChild(here.id, item.id),
          focus: origin,
        }),
      error: (err: unknown) => this.fail(err, 'The collection could not be removed.', this.menuOrigin ?? origin),
    });
  }

  // --- an entry's actions --------------------------------------------------------------------------------------------

  /** A quick action of the library's row menu. */
  protected run(action: QuickAction): void {
    const target = this.menuTarget();
    const origin = this.menuOrigin;
    const running = this.menuRunning;
    if (target?.kind !== 'entry' || !origin) return;
    const entry = target.entry;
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

  private openProgress(entry: Entry, running: RunningWatch, origin: FocusTarget): void {
    const ref = this.dialog.open<ProgressDialogComponent, ProgressDialogData, Position>(ProgressDialogComponent, {
      data: { title: entry.title, at: running.at, seasons: running.seasons },
      width: '420px',
      maxWidth: 'calc(100vw - 32px)',
      autoFocus: 'first-tabbable',
      restoreFocus: false,
    });
    ref.afterClosed().subscribe((to) => {
      if (to) this.perform(this.quick.moveTo(entry, running, to, 'set'), origin);
      else this.focus(origin);
    });
  }

  /** Runs a quick action: its message with Undo, and the entries load again. */
  private perform(call: Observable<QuickResult>, origin: FocusTarget): void {
    call.subscribe({
      next: (result) => this.loadEntries({ message: result.message, undo: result.undo, focus: origin }),
      error: (err: unknown) => this.fail(err, 'The action could not be done.', origin),
    });
  }

  /** Add to collection… on an entry row (step 28.9): the library row menu's item; the page loads again after it. */
  protected addEntryToCollection(entry: Entry): void {
    this.menuActed = true;
    const origin = this.menuOrigin ?? { kind: 'title' as const };
    this.entryCollections.addTo(entry).subscribe({
      next: (added) => {
        if (added) this.reload({ message: added.message, undo: added.undo, focus: origin });
        else this.focus(origin);
      },
      error: (err: unknown) => this.fail(err, 'The entry could not be added to the collection.', origin),
    });
  }

  /** Remove from this collection (an entry): Undo, or the last-member confirmation first. */
  protected removeEntry(entry: Entry): void {
    this.menuActed = true;
    const here = this.collection();
    if (!here) return;
    const emptied = emptiedByRemoval(this.all(), here.id);
    if (emptied.length > 0 && !window.confirm(lastMemberQuestion(entry.title, emptied))) {
      this.focus(this.menuOrigin ?? { kind: 'title' });
      return;
    }
    this.collections.removeEntry(here.id, entry.id).subscribe({
      next: () =>
        this.reload({
          message: `Removed "${entry.title}" from ${here.name}.${emptied.length > 0 ? ` ${here.name} was deleted.` : ''}`,
          undo: emptied.length > 0 ? undefined : () => this.collections.addEntry(here.id, entry.id),
          focus: { kind: 'title' },
        }),
      error: (err: unknown) => this.fail(err, 'The entry could not be removed.', this.menuOrigin ?? { kind: 'title' }),
    });
  }

  // --- the header's -------------------------------------------------------------------------------------------------

  protected editHere(): void {
    const here = this.collection();
    if (here) this.edit(here, { kind: 'header' });
  }

  protected addHereToCollection(): void {
    const here = this.collection();
    if (here) this.addToCollection(here, { kind: 'header' });
  }

  protected deleteHere(): void {
    const here = this.collection();
    if (here) this.deleteCollection(here, { kind: 'header' });
  }

  // --- the add wizard (step 28.10) ---------------------------------------------------------------------------------

  /** + Add entries: the wizard is part of the URL (`add=1`); the history entry is replaced, as in the library. */
  openAdd(): void {
    this.go({ add: true }, true);
  }

  /** The header's New sub-collection: the wizard's New collection step with this collection as the parent. */
  protected newSubCollection(): void {
    const here = this.collection();
    if (!here) return;
    this.openWizard({ start: 'collection', parent: here }, true, (result) => {
      if (!result) return;
      const message = result.collection
        ? `Created "${result.collection.name}".`
        : result.strayEntries
          ? strayEntriesMessage(result.strayEntries)
          : undefined;
      const focus: FocusTarget = result.collection
        ? { kind: 'child', id: result.collection.id, source: 'row' }
        : { kind: 'header' };
      this.reload({ message, focus });
    });
  }

  /** Opens or closes the Fill wizard to match the URL (once the collection is there). */
  private syncAddDialog(): void {
    const here = this.collection();
    if (this.state().add && here && here.id === this.id() && !this.addRef) {
      this.openWizard({ start: 'fill', collection: here }, false, (result) => {
        if (this.state().add) this.go({ add: false }, true);
        // removing its last member deleted this collection: the page leaves with the message
        if (result?.deleted) this.reload({ message: result.deleted });
        else this.reload({ focus: { kind: 'add' } });
      });
    } else if (!this.state().add && this.addRef && this.addData?.start === 'fill') {
      this.addRef.close();
    }
  }

  /** What the open wizard was started with. */
  private addData: AddDialogData | null = null;

  /**
   * Opens the add wizard (its own chunk, loaded on demand) and hands what it did to `closed`, however it closes; a
   * run's new eligible entries first get one ranking overlay.
   */
  private openWizard(data: AddDialogData, restoreFocus: boolean, closed: (result: AddResult | undefined) => void): void {
    if (this.addRef || this.opening) return;
    this.opening = true;
    void import('../../dialogs/add/add.page').then(({ AddPage }) => {
      this.opening = false;
      if (this.destroyed || this.addRef) return;
      if (data.start === 'fill' && !this.state().add) return;
      const ref = this.dialog.open<AddPage, AddDialogData, AddResult>(AddPage, {
        panelClass: 'add-dialog',
        width: '960px',
        maxWidth: '95vw',
        data,
        autoFocus: data.start === 'fill' ? '.new-entry' : 'input[name="name"]',
        restoreFocus,
      });
      this.addRef = ref;
      this.addData = data;
      const wizard = ref.componentInstance;
      ref.afterClosed().subscribe((result) => {
        this.addRef = null;
        this.addData = null;
        const outcome = result ?? wizard.outcome();
        if (outcome?.rankingRun) {
          void this.rankingOverlay.openForNewEntries(outcome.rankingRun.entryIds, outcome.rankingRun.before);
        }
        if (!this.destroyed) closed(outcome);
      });
    });
  }

  // --- helpers ---------------------------------------------------------------------------------------------------

  private fail(err: unknown, fallback: string, origin: FocusTarget): void {
    this.error.set(failureMessage(err, fallback));
    this.focus(origin);
  }

  /** The place the focus goes back to; the heading when that is gone. */
  private focus(target: FocusTarget): void {
    const root = this.host.nativeElement;
    let el: HTMLElement | null = null;
    if (target.kind === 'header') {
      el = root.querySelector<HTMLElement>('.edit-button');
    } else if (target.kind === 'add') {
      el = root.querySelector<HTMLElement>('.add-entries');
    } else if (target.kind === 'child') {
      const card = root.querySelector(`.collection[data-id="${CSS.escape(target.id)}"]`);
      el = card?.querySelector<HTMLElement>(target.source === 'button' ? '.more' : '.collection-link') ?? null;
    } else if (target.kind === 'entry') {
      const link = root.querySelector(`.entry-row[data-id="${CSS.escape(target.id)}"]`);
      const item = link?.closest('app-library-item');
      el = target.source === 'button' ? (item?.querySelector<HTMLElement>('.more') ?? null) : (link as HTMLElement | null);
    }
    (el ?? root.querySelector<HTMLElement>('.title'))?.focus();
  }
}
