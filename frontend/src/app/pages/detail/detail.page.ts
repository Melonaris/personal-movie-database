import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  ElementRef,
  inject,
  Injector,
  OnInit,
  signal,
  TemplateRef,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Observable, Subject, catchError, concatMap, map, of, tap } from 'rxjs';
import { CastAddComponent } from '../../components/cast-add/cast-add.component';
import {
  CastListComponent,
  PersonOptionsEdit,
  PictureEdit,
  RoleEdit,
} from '../../components/cast-list/cast-list.component';
import { EntryFormComponent, LabelSearch } from '../../components/entry-form/entry-form.component';
import { EntryHeroComponent } from '../../components/entry-hero/entry-hero.component';
import { ItemBadgeComponent } from '../../components/item-badge/item-badge.component';
import { LabelOptionsComponent } from '../../components/label-options/label-options.component';
import { TabItem, TabStripComponent, tabId, tabPanelId } from '../../components/tab-strip/tab-strip.component';
import { TagAdderComponent } from '../../components/tag-adder/tag-adder.component';
import { WatchLogComponent } from '../../components/watch-log/watch-log.component';
import { ProgressUpdate, WatchthroughPanelComponent } from '../../components/watchthrough-panel/watchthrough-panel.component';
import { CastRole, NewRoleRequest } from '../../models/cast.model';
import { Entry, EntryRequest, FieldErrors } from '../../models/entry.model';
import { Label } from '../../models/label.model';
import { RankingStatus } from '../../models/ranking.model';
import { CastService } from '../../services/cast.service';
import { EntryService } from '../../services/entry.service';
import { PersonOptionsService } from '../../services/person-options.service';
import { PersonService } from '../../services/person.service';
import { RankingOverlayService } from '../../services/ranking-overlay.service';
import { RankingService } from '../../services/ranking.service';
import { FieldService } from '../../services/field.service';
import { LabelOptionsService } from '../../services/label-options.service';
import { LabelService } from '../../services/label.service';
import { TrailerService } from '../../services/trailer.service';
import { WatchService } from '../../services/watch.service';
import { StartWatchthroughRequest, WatchEvent, WatchEventRequest, Watchthrough } from '../../models/watch.model';
import { Season } from '../../models/tmdb.model';
import { readableErrors } from '../../utils/api-error';
import { shownInHero } from '../../utils/entry-hero';
import { isEntryOption } from '../../utils/entry-options';
import { formatFieldValue } from '../../utils/field-format';
import { errorsOf, fieldValueOf, fieldValuesOf } from '../../utils/field-values';
import { labelSuggestions, latestSuggestions } from '../../utils/label-suggestions';
import { DEFAULT_STATE, toLibraryParams } from '../../utils/library-query';
import { isRankable } from '../../utils/score-format';
import { START_NOTE_STATE } from '../../utils/watch-format';

/** The entry page's tabs (step 26, plan.md → Feature 18 "Tabs"), also the values of `?tab=`. */
export type EntryTab = 'overview' | 'cast' | 'watching';
const ENTRY_TABS: readonly EntryTab[] = ['overview', 'cast', 'watching'];
/** The edit sheet's heading, which names its dialog. */
const EDIT_SHEET_TITLE = 'edit-sheet-title';
/** The tag adder's list: as many tags as `/api/tags` gives at once (its cap). */
const ALL_TAGS_LIMIT = 500;

/**
 * One entry: the hero (step 26: poster, title, score, meta line, genres, overview and the actions, `entry-hero`), the
 * other fields (formatted per type, "needs input" for open tasks), studios, networks and tags, an edit form generated
 * from /api/fields (step 26: in a side sheet over the page, {@link openEdit}), the entry options (items of the hero's more menu, saved as soon as they change), and "move to
 * trash". Entries with a TMDB id link to the comparison screen ("Refresh from TMDB"). Movies show their watch log, series their watchthrough panel; both
 * change the entry too (status, last watched), so it is reloaded after every watch change. The Cast section (step 13)
 * lists the roles with the actors' pictures; every change there loads the cast again. Each studio and network has the
 * `label-options` slot beside its chip (review R113); a change there loads the entry again. The ranking score (step
 * 23.8) sits beside the title; a first watch log or watchthrough makes the entry eligible and opens its ranking rounds,
 * and the entry is loaded again whenever a ranking overlay closed.
 * Below the hero, three tabs (step 26): Overview (the other facts, studios, networks and tags), Cast and Watching. The
 * first tab follows `?tab=`, else the entry's state when it loaded ({@link defaultTab}); picking a tab writes `?tab=`
 * (replacing the history entry). The Overview's tags row ends with the tag adder (`tag-adder`), and every tag chip has a
 * small × to remove it; both save at once ({@link addTag}).
 */
@Component({
  selector: 'app-detail-page',
  imports: [
    MatButtonModule,
    MatChipsModule,
    MatDialogModule,
    MatIconModule,
    RouterLink,
    CastAddComponent,
    CastListComponent,
    EntryFormComponent,
    EntryHeroComponent,
    ItemBadgeComponent,
    LabelOptionsComponent,
    TabStripComponent,
    TagAdderComponent,
    WatchLogComponent,
    WatchthroughPanelComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './detail.page.html',
  styleUrl: './detail.page.scss',
})
export class DetailPage implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly entries = inject(EntryService);
  private readonly fieldService = inject(FieldService);
  private readonly labelService = inject(LabelService);
  private readonly watchService = inject(WatchService);
  private readonly castService = inject(CastService);
  private readonly personService = inject(PersonService);
  private readonly personOptions = inject(PersonOptionsService);
  private readonly labelOptions = inject(LabelOptionsService);
  private readonly trailers = inject(TrailerService);
  private readonly ranking = inject(RankingService);
  private readonly rankingOverlay = inject(RankingOverlayService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  private readonly dialog = inject(MatDialog);

  /** Asks before a role is removed (replaceable in specs). */
  confirm: (message: string) => boolean = (message) => window.confirm(message);
  /** Tells that an actor is already in the cast (replaceable in specs). */
  alert: (message: string) => void = (message) => window.alert(message);
  readonly cast = signal<CastRole[]>([]);
  /** The cast was loaded once (the Cast tab shows its count from then on). */
  private readonly castLoaded = signal(false);
  readonly castBusy = signal(false);
  readonly castErrors = signal<FieldErrors>({});
  readonly pictureErrors = signal<Record<string, string>>({});
  protected readonly castErrorLines = computed(() => readableErrors(this.castErrors()));
  /** Actor suggestions for adding an actor by hand (decision D4). */
  protected readonly actors = latestSuggestions(this.personService.search.bind(this.personService));

  readonly entry = signal<Entry | null>(null);
  readonly notFound = signal(false);
  /** The edit sheet's template (step 26) and, while it is open, its dialog. */
  private readonly editSheet = viewChild.required<TemplateRef<unknown>>('editSheet');
  private editRef: MatDialogRef<unknown> | null = null;
  protected readonly EDIT_SHEET_TITLE = EDIT_SHEET_TITLE;
  /** The edit form is saving. */
  readonly busy = signal(false);
  /** The edit form's server errors (its `serverErrors`), apart from the page's own. */
  readonly editErrors = signal<FieldErrors>({});
  readonly errors = signal<FieldErrors>({});
  /** The page's own errors (outside the form) as lines, the fields named by their labels. */
  protected readonly errorLines = computed(() =>
    readableErrors(this.errors(), (key) => this.fieldService.field(key)?.label),
  );
  private readonly labels = labelSuggestions(this.labelService.search.bind(this.labelService));
  readonly tagSuggestions = this.labels.tags;
  readonly genreSuggestions = this.labels.genres;
  readonly studioSuggestions = this.labels.studios;
  readonly networkSuggestions = this.labels.networks;
  readonly composerSuggestions = this.labels.composers;
  readonly filmmakerSuggestions = this.labels.filmmakers;
  /**
   * The tag adder's suggestions (step 26): every tag the session may see (`/api/tags`, the edit form's session-filtered
   * suggestions, with an empty query and the endpoint's largest limit), loaded whenever the adder opens; the adder
   * matches them fuzzily itself.
   */
  protected readonly allTags = latestSuggestions((q: string) => this.labelService.search('tag', q, ALL_TAGS_LIMIT));
  /** Tag changes wait for each other (each sends the whole list built on the one before). */
  private readonly tagSaves = new Subject<{ id: string; tags: string[] }>();
  private pendingTagSaves = 0;
  readonly watchEvents = signal<WatchEvent[]>([]);
  readonly watchthroughs = signal<Watchthrough[]>([]);
  readonly seasons = signal<Season[]>([]);
  readonly watchErrors = signal<FieldErrors>({});
  readonly watchBusy = signal(false);
  /**
   * The add flow created this series but could not start its watchthrough (decision U7): its note, passed once in the
   * navigation state, shown over the watchthrough panel until a watchthrough is started here.
   */
  readonly startNote = signal<string | null>(startNoteOf(this.router.currentNavigation()?.extras.state));
  protected readonly fields = this.fieldService.fields;
  /** The entry's fields as form values. */
  protected readonly initial = computed(() => {
    const e = this.entry();
    return e ? fieldValuesOf(e) : {};
  });

  protected readonly rows = computed(() => {
    const e = this.entry();
    if (!e) {
      return [];
    }
    return this.fieldService
      .fieldsFor(e.type)
      // the trailer (step 16) has its own button instead of a row
      .filter(
        (f) =>
          f.widget !== 'chips' &&
          f.widget !== 'trailer' &&
          !isEntryOption(f) &&
          f.key !== 'title' &&
          // the poster is shown as the picture itself, not as a row of its path
          f.key !== 'posterPath' &&
          // step 26: what the hero shows (known values only) has no row
          !shownInHero(e, f.key) &&
          e.fieldStates[f.key],
      )
      .map((f) => {
        const value = fieldValueOf(e, f.key)!;
        return {
          key: f.key,
          label: f.label,
          text: formatFieldValue(f, value) || '–',
          needsInput: value.state === 'MISSING' && f.needsInput,
        };
      });
  });

  /** The selected tab: decided once when the entry loads, then only by the user (and the hero's primary action). */
  readonly tab = signal<EntryTab>('overview');
  protected readonly TAB_IDS = 'entry';
  /** Overview (with a dot while a fact needs input), Cast (with the count), Watching. */
  protected readonly tabs = computed<TabItem[]>(() => [
    { id: 'overview', label: 'Overview', marker: this.rows().some((r) => r.needsInput) ? 'needs input' : null },
    { id: 'cast', label: 'Cast', count: this.castLoaded() ? this.cast().length : null },
    { id: 'watching', label: 'Watching' },
  ]);

  protected panelId(tab: EntryTab): string {
    return tabPanelId(this.TAB_IDS, tab);
  }

  protected tabIdOf(tab: EntryTab): string {
    return tabId(this.TAB_IDS, tab);
  }

  /** Shows a tab and writes it to the URL as `?tab=`, replacing the history entry. */
  selectTab(id: string): void {
    const tab = ENTRY_TABS.find((t) => t === id);
    if (!tab) return;
    this.tab.set(tab);
    // no `relativeTo`: empty commands keep the current path and only change the query
    void this.router.navigate([], { queryParams: { tab }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  /** The first tab: `?tab=` when it names one, else the entry's default. */
  private initialTab(e: Entry): EntryTab {
    const asked = this.route.snapshot.queryParamMap.get('tab');
    return ENTRY_TABS.find((t) => t === asked) ?? defaultTab(e);
  }

  /** Plays a trailer key in the overlay (step 16): the entry's, or a link typed in the edit form. */
  protected playTrailer(key: string | null | undefined): void {
    this.trailers.open(key, this.entry()?.title);
  }

  /**
   * The studio and network rows (the genres are in the hero, step 26; the tags row with its adder is always shown).
   * Studios and (series) networks (step 21, plan.md → Feature 12 "Screens") link each name to the library with the
   * advanced filter `studio` / `network` IN [that name] (`browse` is the field key).
   */
  protected readonly labelGroups = computed<{ title: string; labels: Label[]; browse: 'studio' | 'network' }[]>(() => {
    const e = this.entry();
    return e
      ? [
          { title: 'Studio', labels: e.studios ?? [], browse: 'studio' },
          ...(e.type === 'SERIES' ? [{ title: 'Network', labels: e.networks ?? [], browse: 'network' as const }] : []),
        ]
      : [];
  });

  /** The library's query parameters for "entries with this studio / network / tag" (the `adv` filter, Feature 8). */
  protected browseParams(field: 'studio' | 'network' | 'tag', name: string): Record<string, string> {
    return toLibraryParams({ ...DEFAULT_STATE, adv: { field, cmp: 'IN', value: [name] } });
  }

  constructor() {
    // the edit sheet belongs to the page: it does not outlive it
    inject(DestroyRef).onDestroy(() => this.editRef?.close());
    // the rounds of any overlay (login, this entry's) may have changed the score: load the entry again (spec 16.3)
    this.rankingOverlay.closed.pipe(takeUntilDestroyed()).subscribe(() => {
      const e = this.entry();
      if (!e) return;
      this.entries.get(e.id).subscribe({ next: (fresh) => this.entry.set(fresh), error: () => undefined });
    });
    // tag changes one after the other; the last answer is what the page shows (the earlier ones would drop the
    // changes still on their way)
    this.tagSaves
      .pipe(
        concatMap(({ id, tags }) =>
          this.entries.update(id, { tags: tags.length ? tags : null }).pipe(
            map((saved) => ({ saved, err: null as unknown })),
            catchError((err: unknown) => of({ saved: null, err })),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ saved, err }) => this.tagSaved(saved, err));
  }

  ngOnInit(): void {
    this.fieldService.load().subscribe({ error: () => undefined });
    const id = this.route.snapshot.paramMap.get('id') ?? '';
    this.entries.get(id).subscribe({
      next: (e) => {
        this.entry.set(e);
        this.tab.set(this.initialTab(e));
        this.loadWatchData(e);
        this.loadCast(e);
      },
      error: () => this.notFound.set(true),
    });
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Cast (step 13)
  // -----------------------------------------------------------------------------------------------------------------

  private loadCast(e: Entry): void {
    this.castService.list(e.id).subscribe({
      next: (roles) => {
        this.cast.set(roles);
        this.castLoaded.set(true);
      },
      error: (err: unknown) => this.castErrors.set(errorsOf(err)),
    });
  }

  /** Runs one cast change, then loads the cast again (a picture or option shows on every role of the actor). */
  private castChange(call: Observable<unknown>, onError: (err: unknown) => void = (err) => this.castErrors.set(errorsOf(err))): void {
    const e = this.entry();
    if (!e) {
      return;
    }
    this.castBusy.set(true);
    call.subscribe({
      next: () => {
        this.castBusy.set(false);
        this.castErrors.set({});
        this.loadCast(e);
      },
      error: (err: unknown) => {
        this.castBusy.set(false);
        onError(err);
      },
    });
  }

  editRole(edit: RoleEdit): void {
    this.withEntry((id) => this.castChange(this.castService.update(id, edit.role.id, edit.change)));
  }

  removeRole(role: CastRole): void {
    const what = role.character ? `${role.person.name} as ${role.character}` : role.person.name;
    if (this.confirm(`Remove ${what} from the cast?`)) {
      this.withEntry((id) => this.castChange(this.castService.remove(id, role.id)));
    }
  }

  changePicture(edit: PictureEdit): void {
    const call =
      edit.pictureUrl === null
        ? this.personService.removePicture(edit.person.id)
        : this.personService.setPicture(edit.person.id, edit.pictureUrl);
    this.pictureErrors.set({});
    this.castChange(call, (err) => {
      const errors = errorsOf(err);
      this.pictureErrors.set({ [edit.person.id]: readableErrors(errors, () => 'Picture URL').join(' ') });
    });
  }

  savePersonOptions(edit: PersonOptionsEdit): void {
    this.castChange(this.personOptions.save(edit.person.id, edit.change));
  }

  /**
   * Saves a studio's or network's options (what `label-options` emits, review R113), then loads the entry again, so its
   * labels show what is saved, also after a failure (the slot starts again from the label).
   */
  saveLabelOptions(kind: 'studio' | 'network', label: Label, change: object): void {
    const e = this.entry();
    if (!e) {
      return;
    }
    const reload = () =>
      this.entries.get(e.id).subscribe({
        next: (fresh) => this.entry.set(fresh),
        error: (err: unknown) => this.errors.set(errorsOf(err)),
      });
    this.labelOptions.save(kind, label.id, change).subscribe({
      next: () => {
        this.errors.set({});
        reload();
      },
      error: (err: unknown) => {
        this.errors.set(errorsOf(err));
        reload();
      },
    });
  }

  /** Adds an actor by hand (decision D4). */
  addRole(request: NewRoleRequest): void {
    this.withEntry((id) => this.castChange(this.castService.add(id, request)));
  }

  /** D4: the picked actor and character are already in the cast; nothing was sent (the user's follow-up, 2026-11-22). */
  duplicateRole(role: CastRole): void {
    const what = role.character ? `${role.person.name} as ${role.character}` : `${role.person.name} without a character`;
    this.alert(`${what} is already in this entry's cast. It is not added again.`);
  }

  searchActors(q: string): void {
    this.actors.search(q);
  }

  private loadWatchData(e: Entry): void {
    if (e.type === 'MOVIE') {
      this.watchService.events(e.id).subscribe({ next: (list) => this.watchEvents.set(list), error: () => undefined });
    } else {
      this.watchService.watchthroughs(e.id).subscribe({
        next: (w) => {
          this.watchthroughs.set(w.items);
          this.seasons.set(w.seasons);
        },
        error: () => undefined,
      });
    }
  }

  /**
   * Runs one watch change, then reloads the entry and the watch data (the status and last watched may have changed).
   * With `rank` (a change that can give the entry its first watch history, step 23.8): if the reloaded entry takes part
   * in the ranking now, its rounds open (ranking-spec 14.2), decided by `rank.before`, the status read before the change.
   */
  private change(call: Observable<unknown>, rank?: { before: RankingStatus | null }): void {
    const e = this.entry();
    if (!e) {
      return;
    }
    this.watchBusy.set(true);
    call.subscribe({
      next: () => {
        this.watchErrors.set({});
        this.watchBusy.set(false);
        this.entries.get(e.id).subscribe({
          next: (fresh) => {
            this.entry.set(fresh);
            if (rank && isRankable(fresh)) void this.rankingOverlay.openForNewEntry(fresh.id, rank.before);
          },
          error: (err: unknown) => this.watchErrors.set(errorsOf(err)),
        });
        this.loadWatchData(e);
      },
      error: (err: unknown) => {
        this.watchBusy.set(false);
        this.watchErrors.set(errorsOf(err));
      },
    });
  }

  logViewing(request: WatchEventRequest): void {
    this.withEntry((id) => this.changeMayRank(this.watchService.logEvent(id, request)));
  }

  /**
   * A watch change that may make the entry eligible for the ranking (a first viewing or watchthrough, step 23.8). If it
   * doesn't take part yet, the ranking status is read first, while it still describes only the other entries (spec
   * 14.2: 6 rounds when they are all settled, else 1); a failed read only means 1 round. An entry that already takes
   * part just changes.
   */
  private changeMayRank(call: Observable<unknown>): void {
    const e = this.entry();
    if (!e) {
      return;
    }
    if (isRankable(e)) {
      this.change(call);
      return;
    }
    this.watchBusy.set(true);
    this.ranking
      .status()
      .pipe(catchError(() => of(null)))
      .subscribe((before) => this.change(call, { before }));
  }

  removeViewing(eventId: string): void {
    this.withEntry((id) => this.change(this.watchService.deleteEvent(id, eventId)));
  }

  startWatching(request: StartWatchthroughRequest): void {
    this.withEntry((id) =>
      this.changeMayRank(this.watchService.start(id, request).pipe(tap(() => this.startNote.set(null)))),
    );
  }

  setProgress(update: ProgressUpdate): void {
    this.withEntry((id) => this.change(this.watchService.setProgress(id, update.id, update.progress)));
  }

  finishWatchthrough(wid: string): void {
    this.withEntry((id) => this.change(this.watchService.finish(id, wid)));
  }

  abandonWatchthrough(wid: string): void {
    this.withEntry((id) => this.change(this.watchService.abandon(id, wid)));
  }

  removeWatchthrough(wid: string): void {
    this.withEntry((id) => this.change(this.watchService.deleteWatchthrough(id, wid)));
  }

  /**
   * The hero's primary action (step 26): switches to the Watching tab and opens its form there, i.e. focuses its first
   * input (the movie's watch log, or the series' start or progress inputs).
   */
  openWatchForm(): void {
    if (this.tab() !== 'watching') this.selectTab('watching');
    afterNextRender(
      () => this.host.nativeElement.querySelector<HTMLElement>('[data-section=watching] input')?.focus(),
      { injector: this.injector },
    );
  }

  private withEntry(run: (id: string) => void): void {
    const e = this.entry();
    if (e) {
      run(e.id);
    }
  }

  // -----------------------------------------------------------------------------------------------------------------
  // The edit sheet (step 26, plan.md → Feature 18 "Edit")
  // -----------------------------------------------------------------------------------------------------------------

  /**
   * Edit: the entry form in a dialog, a side sheet at the right edge (520 px, full height) on a desktop and full screen
   * on a phone (styles.scss `.edit-sheet`); the page stays behind it. Escape, the backdrop, the close button and Cancel
   * close it without saving; the focus goes back to where it was (the hero's Edit button).
   */
  openEdit(): void {
    if (this.editRef || !this.entry()) {
      return;
    }
    this.editErrors.set({});
    this.busy.set(false);
    const ref = this.dialog.open(this.editSheet(), {
      panelClass: 'edit-sheet',
      position: { top: '0', right: '0' },
      width: '520px',
      maxWidth: '100vw',
      height: '100dvh',
      maxHeight: '100dvh',
      ariaLabelledBy: EDIT_SHEET_TITLE,
      autoFocus: 'app-entry-form input',
      restoreFocus: true,
    });
    this.editRef = ref;
    ref.afterClosed().subscribe(() => {
      if (this.editRef === ref) this.editRef = null;
    });
  }

  /** Closes the edit sheet (Cancel, the close button). */
  closeEdit(): void {
    this.editRef?.close();
  }

  /** Saves the edit form; the sheet closes and the page behind it shows the saved entry. Errors stay in the form. */
  save(request: EntryRequest): void {
    const e = this.entry();
    if (!e) {
      return;
    }
    this.busy.set(true);
    this.entries.update(e.id, request).subscribe({
      next: (updated) => {
        this.entry.set(updated);
        this.editErrors.set({});
        this.busy.set(false);
        this.closeEdit();
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.editErrors.set(errorsOf(err));
      },
    });
  }

  /**
   * Saves a changed entry option. The entry shows the new value right away; if saving fails it is set back, so the
   * option springs back to what is actually saved.
   */
  saveOptions(change: EntryRequest): void {
    const e = this.entry();
    if (e) {
      // the options are properties of the entry under the same names
      this.entry.set(Object.assign({}, e, change));
      this.entries.update(e.id, change).subscribe({
        next: (updated) => {
          this.entry.set(updated);
          this.errors.set({});
        },
        error: (err: unknown) => {
          this.entry.set(e);
          this.errors.set(errorsOf(err));
        },
      });
    }
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Tags (step 26, plan.md → Feature 18 "Tags")
  // -----------------------------------------------------------------------------------------------------------------

  /** The tag adder opened: the tags the session may see are loaded again (a tag added elsewhere shows up). */
  loadAllTags(): void {
    this.allTags.search('');
  }

  /**
   * Adds a tag (an existing tag's name or a new one) and saves at once. The entry's whole tag list goes through the
   * entry update (there is no endpoint for one tag), as names, like the edit form sends them: the backend links each
   * to the visible tag of that name or creates a visible one, and in normal mode leaves the hidden links untouched, so
   * a name that only a hidden tag has never conflicts and nothing tells that one exists. The chip shows right away.
   */
  addTag(name: string): void {
    const e = this.entry();
    const wanted = name.trim();
    if (!e || wanted === '' || e.tags.some((t) => sameName(t.name, wanted))) {
      return;
    }
    const label = this.allTags.list().find((t) => sameName(t.name, wanted)) ?? { id: `new:${wanted}`, name: wanted };
    this.saveTags(e, [...e.tags, label]);
  }

  /** Removes a tag from the entry (the chip's ×) and saves at once, like {@link addTag}. */
  removeTag(label: Label): void {
    const e = this.entry();
    if (e && e.tags.some((t) => t.id === label.id)) {
      this.saveTags(e, e.tags.filter((t) => t.id !== label.id));
    }
  }

  private saveTags(e: Entry, tags: Label[]): void {
    this.entry.set({ ...e, tags });
    this.pendingTagSaves++;
    this.tagSaves.next({ id: e.id, tags: tags.map((t) => t.name) });
  }

  /**
   * A tag change answered. Once none is left on its way, the entry shows what is saved: the last answer, or after a
   * failure the entry loaded again (the chips spring back), with the error under the page.
   */
  private tagSaved(saved: Entry | null, err: unknown): void {
    this.pendingTagSaves--;
    if (err) this.errors.set(errorsOf(err));
    else this.errors.set({});
    if (this.pendingTagSaves > 0) return;
    if (saved) {
      this.entry.set(saved);
      return;
    }
    const e = this.entry();
    if (e) this.entries.get(e.id).subscribe({ next: (fresh) => this.entry.set(fresh), error: () => undefined });
  }

  searchLabels(search: LabelSearch): void {
    this.labels.search(search.kind, search.query);
  }

  moveToTrash(): void {
    const e = this.entry();
    if (e) {
      this.entries.delete(e.id).subscribe({
        next: () => void this.router.navigateByUrl('/'),
        error: (err: unknown) => this.errors.set(errorsOf(err)),
      });
    }
  }
}

/**
 * The tab an entry opens on (plan.md → Feature 18): Watching while a watchthrough runs or when it was never watched (no
 * watch history: it takes no part in the ranking, the backend's same definition), otherwise Overview.
 */
export function defaultTab(e: Entry): EntryTab {
  return e.watchthroughStatus === 'IN_PROGRESS' || !isRankable(e) ? 'watching' : 'overview';
}

/** Tag names compare ignoring case, as the backend links them (review R12). */
function sameName(a: string, b: string): boolean {
  return a.toLowerCase() === b.toLowerCase();
}

/** The add flow's start note from a navigation state, if it carries one. */
function startNoteOf(state: Record<string, unknown> | undefined): string | null {
  const note = state?.[START_NOTE_STATE];
  return typeof note === 'string' && note ? note : null;
}
