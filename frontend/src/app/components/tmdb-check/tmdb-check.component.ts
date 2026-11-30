import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { CastPick } from '../../models/cast.model';
import { Collection } from '../../models/collection.model';
import { EntryRequest, FieldErrors } from '../../models/entry.model';
import { EntryType, FieldDef, FieldValue } from '../../models/field.model';
import { Label, LabelKind } from '../../models/label.model';
import { TmdbCompany, TmdbFilmmaker, TmdbValues } from '../../models/tmdb.model';
import { readableErrors } from '../../utils/api-error';
import { isEntryOption } from '../../utils/entry-options';
import {
  COLLECTIONS_KEY,
  chosenProblems,
  collectionsErrorLine,
  withoutCollectionErrors,
} from '../../utils/entry-collections';
import {
  CheckStatus,
  LAST_WATCHED_DEFAULT,
  STATUS_PILL,
  lastWatchedProblem,
  statusOptionsFor,
} from '../../utils/add-status';
import { fullDate } from '../../utils/dates';
import { formatFieldValue, inputText, validateFieldValue } from '../../utils/field-format';
import { focusFirstError } from '../../utils/first-error-focus';
import { ShortPreviewRequest, ShortTitle } from '../../models/short.model';
import { ShortsInputComponent } from '../shorts-input/shorts-input.component';
import { MISSING, appliesTo, known, toEntryRequest } from '../../utils/field-values';
import { posterUrl, seasonsSummary, tmdbValueOf, withTmdbGenreIds } from '../../utils/tmdb-values';
import { candidatesOf, checkedOf, firstTwo, isFilmmakerKey, isTicked, sendTicked, tickedOf, toggled } from '../../utils/filmmaker-ticks';
import {
  companiesOf,
  companyToggled,
  firstOnly,
  isCompanyKey,
  isCompanyTicked,
  sendCompanies,
  tickedCompanies,
} from '../../utils/company-ticks';
import { START_TEXT, StartProgress, startProgressOf } from '../../utils/watch-format';
import { firstTicked, keywordToggled, sendKeywords, tickedNames } from '../../utils/keyword-ticks';
import { CastPickerComponent } from '../cast-picker/cast-picker.component';
import { EntryCard } from '../entry-card/entry-card.component';
import { EntryCollectionsComponent } from '../entry-collections/entry-collections.component';
import { LabelSearch, NEEDS_VALUE_OR_UNKNOWN } from '../entry-form/entry-form.component';
import { EntryOptionsComponent } from '../entry-options/entry-options.component';
import { KeywordChipsComponent, KeywordToggle } from '../keyword-chips/keyword-chips.component';
import { LabelChipsComponent } from '../label-chips/label-chips.component';
import { LastWatchedComponent } from '../last-watched/last-watched.component';
import { ReferenceInputComponent } from '../reference-input/reference-input.component';
import { SegmentedControlComponent } from '../segmented-control/segmented-control.component';
import { StartProgressComponent } from '../start-progress/start-progress.component';
import { ToggleSwitchComponent } from '../toggle-switch/toggle-switch.component';
import { TrailerInputComponent } from '../trailer-input/trailer-input.component';
import { ValueOrUnknownComponent } from '../value-or-unknown/value-or-unknown.component';

/**
 * What Next emits (step 18.10): the create request (status Watchlist for Watching), the finished entry as the Preview
 * card and summary, and, for Watching (a series only), where the watchthrough starts after the create.
 */
export interface CheckResult {
  request: EntryRequest;
  card: EntryCard;
  start: StartProgress | null;
  /** The links of the Shorts row, added to the entry after the create; absent without any. */
  shorts?: string[];
}

/** How a row's value cell is drawn. */
type RowKind = 'status' | 'chips' | 'label-list' | 'reference' | 'reference-list' | 'trailer' | 'poster' | 'value';

/** One row of the Check step. */
export interface CheckRow {
  field: FieldDef;
  kind: RowKind;
  /** TMDB's value, or undefined when TMDB doesn't provide the field. */
  tmdb: FieldValue | undefined;
  /** The row has a "Take from TMDB" switch: TMDB has a value (genres and the status never have one). */
  switchable: boolean;
  /** The switch is on: TMDB's value is taken. */
  applied: boolean;
  /** TMDB's value as the input's placeholder while the switch is off. */
  placeholder: string;
}

/** Widgets that show no placeholder: switching off starts the own value from TMDB's (plan.md → closest readings). */
const NO_PLACEHOLDER = new Set(['date', 'select', 'boolean']);

/**
 * The add flow's Check step (step 18.9, plan.md → Feature 9 "Add dialog" 3): accept TMDB's data or write your own.
 * One row per editable field of the type: label (96 px) · value · "Take from TMDB" switch (128 px; the slot stays
 * empty where TMDB has no value). On (the default where TMDB has a value), TMDB's value is shown flat and read-only;
 * off, the same input is editable, starts empty (a date or select from TMDB's value) and shows TMDB's value as its
 * placeholder, so nothing is taken from it. Each field that needs input must have a value or be marked unknown before
 * saving, as with every create.
 *
 * The status is the sliding Watchlist · Watching · Watched control (Watchlist by default). Genres have no switch:
 * chips prefilled with TMDB's, suggestions from the page (the session's genres) plus TMDB's not chosen yet; TMDB's go
 * back by TMDB id. The trailer has the switch and Preview (TMDB's or the typed link), or just the Unknown tick when TMDB
 * has none. Seasons of a series are one row with a switch; the composer offers TMDB's candidates as a choice when
 * there are several and is sent by TMDB person id (`tmdbComposerId`). The Director (movies) or Creator (series) row
 * (step 20) lists all of TMDB's candidates as checkboxes, at most the first two ticked, and sends the ticked ones by
 * TMDB person id (`tmdbDirectorIds` / `tmdbCreatorIds`; none ticked leaves the field empty); switched off, it is the
 * movable chips of one's own names. The Studio row and (series) the Network row (step 21) do the same with TMDB's
 * studios and networks, only the first ticked, sent by TMDB id (`tmdbStudioIds` / `tmdbNetworkIds`); switched off, or
 * without a candidate, they are chips of names like the genres. The Cast (step 13) offers TMDB's first 20 actors
 * in two columns with their photos on request (decision U9); the ticked roles go into the same create as `addCast`,
 * nothing is ticked by default. The Keywords row (step 34) offers TMDB's keywords as tags (`app-keyword-chips`): the
 * first 15 ticked, the rest behind "Show more" unticked; the ticked names go into the create as `addTags`. The entry
 * options start from the preview and over again for each new title.
 *
 * Watching (decision U7) is present only for a series; with it, the Season and Episode inputs (S1E1 by default) show
 * below the control and are checked against TMDB's seasons while that row is taken. If Watching ever disappears while
 * picked, the status falls back to Watchlist. With Watched, the required Last watched date (1 January 2000 by default)
 * shows below the control and goes into the request as `lastWatchedOn`.
 *
 * Saves nothing itself: Next validates and emits a `CheckResult` (the request, the Preview card, the start progress);
 * the page shows the Preview step and creates from there. Inputs and outputs only.
 */
@Component({
  selector: 'app-tmdb-check',
  imports: [ShortsInputComponent, 
    MatButtonModule,
    ValueOrUnknownComponent,
    LabelChipsComponent,
    ReferenceInputComponent,
    TrailerInputComponent,
    EntryOptionsComponent,
    CastPickerComponent,
    SegmentedControlComponent,
    StartProgressComponent,
    LastWatchedComponent,
    ToggleSwitchComponent,
    EntryCollectionsComponent,
    KeywordChipsComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './tmdb-check.component.html',
  styleUrl: './tmdb-check.component.scss',
})
export class TmdbCheckComponent {
  /** All fields from /api/fields. */
  readonly fields = input<FieldDef[]>([]);
  readonly tmdb = input.required<TmdbValues>();
  readonly tagSuggestions = input<Label[]>([]);
  readonly genreSuggestions = input<Label[]>([]);
  /** Studio and network suggestions (step 21) for the last `labelSearch` of kind `studio` / `network`. */
  readonly studioSuggestions = input<Label[]>([]);
  readonly networkSuggestions = input<Label[]>([]);
  /** Composer suggestions (step 15) for the last `labelSearch` of kind `composer`. */
  readonly composerSuggestions = input<Label[]>([]);
  /** Director and creator suggestions (step 20) for the last `labelSearch` of kind `filmmaker`. */
  readonly filmmakerSuggestions = input<Label[]>([]);
  readonly serverErrors = input<FieldErrors>({});
  readonly busy = input(false);
  /**
   * The collections row (step 28.11): every collection the session sees, or null for no row (the add dialog's
   * collection mode). The chosen ones go into the request as `collectionIds`.
   */
  readonly collections = input<Collection[] | null>(null);

  readonly checked = output<CheckResult>();
  readonly cancelled = output<void>();
  readonly labelSearch = output<LabelSearch>();
  /** What the add dialog knows about the shorts' titles, by key. */
  readonly shortTitles = input<Readonly<Record<string, ShortTitle>>>({});
  /** A short's title is wanted. */
  readonly shortLookup = output<string>();
  /** A short to play; the page opens it. */
  readonly shortPreview = output<ShortPreviewRequest>();
  /** A trailer key to play (step 16): TMDB's, or the overwrite link as typed; the page opens the overlay. */
  readonly trailerPreview = output<string>();

  /** Switches turned off (key → false). */
  protected readonly apply = signal<Record<string, boolean>>({});
  /** The user's own values (overwrites, and fields TMDB doesn't provide). */
  protected readonly own = signal<Record<string, FieldValue>>({});
  readonly status = signal<CheckStatus>('WANT_TO_WATCH');
  /** The Season and Episode inputs as typed (with Watching only; S1E1 by default). */
  readonly startSeason = signal<string>(START_TEXT.season);
  readonly startEpisode = signal<string>(START_TEXT.episode);
  /** The Last watched input as typed (with Watched only; 1 January 2000 by default). */
  readonly lastWatched = signal<string>(LAST_WATCHED_DEFAULT);
  protected readonly applySeasons = signal(true);
  /** The roles ticked in the Cast section (step 13), sent as `addCast`. */
  protected readonly picks = signal<CastPick[]>([]);
  /** The ticked TMDB keyword ids of the Keywords row (step 34), sent by name as `addTags`. */
  protected readonly keywordTicks = signal<number[]>([]);
  protected readonly keywords = computed(() => this.tmdb().keywords ?? []);
  protected readonly localErrors = signal<FieldErrors>({});
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  /** The last typed genre text, to offer TMDB's genres that match it. */
  private readonly genreQuery = signal('');
  /** TMDB's composer candidates (step 15) and the chosen one's index (the first by default). */
  protected readonly composers = computed(() => this.tmdb().composers ?? []);
  protected readonly composerChoice = signal(0);
  /** The ticked TMDB person ids of the director / creator row (step 20), by field key. */
  protected readonly ticked = signal<Record<string, number[]>>({});
  /** The ticked TMDB ids of the studio / network row (step 21), by field key. */
  protected readonly companyTicks = signal<Record<string, number[]>>({});
  private readonly options = viewChild(EntryOptionsComponent);
  /** The collections row's chosen ids (step 28.11). */
  readonly collectionIds = signal<string[]>([]);
  /** The Shorts row's pills. */
  protected readonly shortLinks = signal<string[]>([]);
  protected readonly shortsError = computed(() => this.localErrors()['shorts'] ?? null);
  private readonly shortsInput = viewChild(ShortsInputComponent);

  protected setShortsProblem(problem: string | null): void {
    this.localErrors.update(({ shorts: _removed, ...rest }) => ({ ...rest, ...(problem ? { shorts: problem } : {}) }));
  }
  /** The entry being made as far as the collections row cares: the entry options' part of the request. */
  protected readonly optionsPart = computed(() => {
    const part = {} as EntryRequest;
    this.options()?.addTo(part);
    return part;
  });
  /** The collections row's error: a chosen one that can't hold the entry, else the refused create's lines. */
  protected readonly collectionsError = computed(
    () => this.localErrors()[COLLECTIONS_KEY] ?? collectionsErrorLine(this.serverErrors()),
  );

  protected readonly type = computed(() => this.tmdb().type);
  protected readonly seasons = computed(() => (this.type() === 'SERIES' ? (this.tmdb().seasons ?? []) : []));
  protected readonly seasonsText = computed(() => seasonsSummary(this.seasons()));
  protected readonly statusOptions = computed(() => statusOptionsFor(this.type()));
  /** The Season and Episode inputs show: Watching is picked (a series only). */
  protected readonly watching = computed(() => this.status() === 'WATCHING');
  /** The Last watched input shows: Watched is picked. */
  protected readonly watched = computed(() => this.status() === 'WATCHED');

  /** Editable fields of the type, except `type` (fixed) and the entry options. */
  readonly formFields = computed<FieldDef[]>(() =>
    this.fields().filter((f) => appliesTo(f, this.type()) && !f.readOnly && f.key !== 'type' && !isEntryOption(f)),
  );

  readonly rows = computed<CheckRow[]>(() =>
    this.formFields().map((field) => {
      const chosen = this.composers()[this.composerChoice()];
      const tmdb = field.key === 'composer' ? (chosen ? known(chosen.name) : undefined) : tmdbValueOf(this.tmdb(), field.key);
      const kind = kindOf(field);
      const switchable = !!tmdb && kind !== 'chips' && kind !== 'status';
      // step 21: a studio or network row without TMDB candidates is the chips input (no switch)
      return {
        field,
        kind,
        tmdb,
        switchable,
        applied: switchable && this.apply()[field.key] !== false,
        placeholder: tmdb && !NO_PLACEHOLDER.has(field.widget) ? inputText(field, tmdb) : '',
      };
    }),
  );

  /** The value each field will be saved with. */
  readonly effective = computed<Record<string, FieldValue>>(() => {
    const result: Record<string, FieldValue> = {};
    for (const row of this.rows()) {
      result[row.field.key] = this.valueFor(row);
    }
    return result;
  });

  /** The genre suggestions: the session's genres, then TMDB's not chosen yet that match the typed text (no duplicates). */
  protected readonly genreOffer = computed<Label[]>(() => {
    const query = this.genreQuery().trim().toLowerCase();
    const seen = new Set(this.genreSuggestions().map((l) => l.name.toLowerCase()));
    const fromTmdb = (this.tmdb().genres ?? [])
      .filter((g) => query !== '' && g.name.toLowerCase().includes(query) && !seen.has(g.name.toLowerCase()))
      .map((g) => ({ id: `tmdb-${g.tmdbGenreId ?? g.name}`, name: g.name }));
    return [...this.genreSuggestions(), ...fromTmdb];
  });

  /** The finished entry as the Preview step shows it: the card and the summary (step 18.10). */
  readonly card = computed<EntryCard>(() => {
    const v = this.effective();
    const fields = new Map(this.formFields().map((f) => [f.key, f]));
    const text = (key: string): string | undefined => {
      const f = fields.get(key);
      const value = v[key];
      return f && value?.state === 'KNOWN' ? formatFieldValue(f, value) || undefined : undefined;
    };
    const names = (key: string): string[] => {
      const value = v[key];
      return value?.state === 'KNOWN' && Array.isArray(value.value) ? (value.value as string[]) : [];
    };
    const raw = (key: string): string | undefined => {
      const value = v[key];
      return value?.state === 'KNOWN' && value.value !== null && value.value !== '' ? String(value.value) : undefined;
    };
    const release = raw('releaseDate');
    const year = release ? Number(release.slice(0, 4)) : undefined;
    return {
      type: this.type(),
      title: text('title') ?? '',
      year: year !== undefined && Number.isFinite(year) ? year : undefined,
      pill: STATUS_PILL[this.status()],
      lastWatched: this.watched() && !lastWatchedProblem(this.lastWatched()) ? fullDate(this.lastWatched()) : undefined,
      releaseDate: release ? fullDate(release) : undefined,
      runtime: text('runtimeMinutes'),
      seasons: this.seasons().length && this.applySeasons() ? this.seasonsText() : undefined,
      trailer: raw('trailer'),
      castCount: this.picks().length,
      genres: names('genre'),
      studios: names('studio'),
      networks: this.type() === 'SERIES' ? names('network') : undefined,
      posterPath: raw('posterPath'),
    };
  });

  protected readonly generalError = computed(() => {
    const known = new Set(this.formFields().map((f) => f.key));
    const other = Object.entries(withoutCollectionErrors(this.serverErrors())).filter(([k]) => !known.has(k));
    return other.length ? readableErrors(Object.fromEntries(other)).join(' ') : null;
  });

  constructor() {
    // a new TMDB title starts over: every switch on, TMDB's genres chosen, Watchlist
    // (the entry options start over by themselves)
    effect(() => {
      const tmdb = this.tmdb();
      untracked(() => {
        const start: Record<string, FieldValue> = {};
        const genres = tmdb.genres?.map((g) => g.name) ?? [];
        if (genres.length) {
          start['genre'] = known(genres);
        }
        this.apply.set({});
        this.own.set(start);
        this.status.set('WANT_TO_WATCH');
        this.startSeason.set(START_TEXT.season);
        this.startEpisode.set(START_TEXT.episode);
        this.lastWatched.set(LAST_WATCHED_DEFAULT);
        this.applySeasons.set(true);
        this.picks.set([]);
        // step 34: TMDB's first keywords are ticked; the user clicks away the ones they don't want
        this.keywordTicks.set(firstTicked(tmdb.keywords));
        this.composerChoice.set(0);
        // step 20: at most the first two of TMDB's directors or creators are ticked (the user's choice, 2026-11-23)
        this.ticked.set({
          director: firstTwo(tmdb.directors),
          creator: firstTwo(tmdb.creators),
        });
        // step 21: only the first of TMDB's studios and networks is ticked (the user's choice, 2026-11-24)
        this.companyTicks.set({ studio: firstOnly(tmdb.studios), network: firstOnly(tmdb.networks) });
        this.genreQuery.set('');
        this.collectionIds.set([]);
        this.shortLinks.set([]);
        this.localErrors.set({});
      });
    });
    // decision U7: Watching is there for a series only; if it ever disappears while picked, Watchlist is picked
    effect(() => {
      if (this.type() !== 'SERIES' && this.status() === 'WATCHING') {
        this.status.set('WANT_TO_WATCH');
      }
    });
  }

  /** The value a row stands for: TMDB's while its switch is on, else one's own. */
  protected valueFor(row: CheckRow): FieldValue {
    if (row.kind === 'status') {
      const status = this.status();
      // decision U7: Watching is saved as Watchlist, the watchthrough is started after the create (step 18.10)
      return known(status === 'WATCHING' ? 'WANT_TO_WATCH' : status);
    }
    if (row.applied && row.kind === 'reference-list') {
      const names = this.tickedOf(row.field.key).map((c) => c.name);
      return names.length ? known(names) : MISSING;
    }
    if (row.applied && row.kind === 'label-list') {
      const names = this.tickedCompaniesOf(row.field.key).map((c) => c.name);
      return names.length ? known(names) : MISSING;
    }
    if (row.applied) {
      return row.tmdb!;
    }
    return this.own()[row.field.key] ?? MISSING;
  }

  protected tmdbPoster(row: CheckRow): string | null {
    return row.tmdb?.state === 'KNOWN' && typeof row.tmdb.value === 'string' ? posterUrl(row.tmdb.value, 'w92') : null;
  }

  setStatus(status: CheckStatus): void {
    this.status.set(status);
    this.clearError('status');
  }

  setStartSeason(text: string): void {
    this.startSeason.set(text);
    this.clearError('status');
  }

  setStartEpisode(text: string): void {
    this.startEpisode.set(text);
    this.clearError('status');
  }

  setLastWatched(text: string): void {
    this.lastWatched.set(text);
    this.clearError('status');
  }

  /** Where the watchthrough starts, or the problem with the inputs: checked against TMDB's seasons while taken. */
  private startProgress(): ReturnType<typeof startProgressOf> | null {
    if (!this.watching()) {
      return null;
    }
    const known = this.applySeasons() ? this.seasons() : [];
    return startProgressOf(known, this.startSeason(), this.startEpisode());
  }

  /** Turns a row's switch on or off. Off, the own value starts empty (a date or select from TMDB's value). */
  setApplied(row: CheckRow, applied: boolean): void {
    this.apply.update((a) => ({ ...a, [row.field.key]: applied }));
    if (!applied && row.tmdb && !this.own()[row.field.key] && NO_PLACEHOLDER.has(row.field.widget)) {
      this.setOwn(row.field.key, row.tmdb);
    }
    this.clearError(row.field.key);
  }

  setOwn(key: string, value: FieldValue): void {
    this.own.update((o) => ({ ...o, [key]: value }));
    this.clearError(key);
  }

  private clearError(key: string): void {
    this.localErrors.update((e) => {
      const { [key]: _removed, ...rest } = e;
      return rest;
    });
  }

  protected errorFor(key: string): string | null {
    return this.localErrors()[key] ?? this.serverErrors()[key] ?? null;
  }

  /** TMDB's directors (movies) or creators (series) of the row (step 20), in TMDB's order. */
  protected candidatesOf(key: string): TmdbFilmmaker[] {
    return candidatesOf(this.tmdb(), key);
  }

  /** The ticked candidates of the row, in TMDB's order. */
  private tickedOf(key: string): TmdbFilmmaker[] {
    return tickedOf(this.candidatesOf(key), this.ticked()[key] ?? []);
  }

  protected isTicked(key: string, candidate: TmdbFilmmaker): boolean {
    return isTicked(candidate, this.ticked()[key] ?? []);
  }

  setTicked(key: string, candidate: TmdbFilmmaker, checked: boolean): void {
    this.ticked.update((t) => ({ ...t, [key]: toggled(t[key] ?? [], candidate, checked) }));
    this.clearError(key);
  }

  protected readonly checkedOf = checkedOf;

  /** TMDB's studios or networks of the row (step 21), in TMDB's order. */
  protected companiesOf(key: string): TmdbCompany[] {
    return companiesOf(this.tmdb(), key);
  }

  private tickedCompaniesOf(key: string): TmdbCompany[] {
    return tickedCompanies(this.companiesOf(key), this.companyTicks()[key] ?? []);
  }

  protected isCompanyTicked(key: string, candidate: TmdbCompany): boolean {
    return isCompanyTicked(candidate, this.companyTicks()[key] ?? []);
  }

  setCompanyTicked(key: string, candidate: TmdbCompany, checked: boolean): void {
    this.companyTicks.update((t) => ({ ...t, [key]: companyToggled(t[key] ?? [], candidate, checked) }));
    this.clearError(key);
  }

  /** The suggestions of a chips row: the genres' offer, the session's studios or networks (step 21), or tags. */
  protected chipSuggestions(key: string): Label[] {
    switch (key) {
      case 'genre':
        return this.genreOffer();
      case 'studio':
        return this.studioSuggestions();
      case 'network':
        return this.networkSuggestions();
      default:
        return this.tagSuggestions();
    }
  }

  /** A keyword chip was clicked (step 34). */
  setKeywordTicked(toggle: KeywordToggle): void {
    this.keywordTicks.update((t) => keywordToggled(t, toggle.keyword, toggle.ticked));
  }

  protected chooseComposer(event: Event): void {
    this.composerChoice.set(Number((event.target as HTMLSelectElement).value));
  }

  protected searchLabels(field: FieldDef, query: string): void {
    if (field.key === 'genre') {
      this.genreQuery.set(query);
    }
    const kind: LabelKind = isCompanyKey(field.key) ? field.key : field.key === 'genre' ? 'genre' : 'tag';
    this.labelSearch.emit({ kind, query });
  }

  /** Next: validates and emits the create request with the Preview card; returns whether it was valid. */
  submit(): boolean {
    const values = this.effective();
    const errors: FieldErrors = {};
    const start = this.startProgress();
    if (start && 'problem' in start) {
      errors['status'] = start.problem;
    }
    const lastWatchedError = this.watched() ? lastWatchedProblem(this.lastWatched()) : null;
    if (lastWatchedError) {
      errors['status'] = lastWatchedError;
    }
    for (const f of this.formFields()) {
      const v = values[f.key] ?? MISSING;
      const message = validateFieldValue(f, v);
      if (message) {
        errors[f.key] = message;
      } else if (f.needsInput && v.state === 'MISSING') {
        errors[f.key] = `${f.label} ${NEEDS_VALUE_OR_UNKNOWN}`;
      }
    }
    const list = this.collections();
    const misfits = list ? chosenProblems(list, this.collectionIds(), this.optionsPart()) : null;
    if (misfits) {
      errors[COLLECTIONS_KEY] = misfits;
    }
    const shorts = this.shortsInput()?.commit() ?? { links: [] };
    if ('error' in shorts) {
      errors['shorts'] = shorts.error;
    }
    this.localErrors.set(errors);
    if (Object.keys(errors).length || 'error' in shorts) {
      // review R86: to the first row with an error once it is rendered
      afterNextRender(() => focusFirstError(this.host.nativeElement), { injector: this.injector });
      return false;
    }
    const chosen = Object.fromEntries(Object.entries(values).filter(([, v]) => v.state !== 'MISSING'));
    // TMDB's genres go by their TMDB id, so the backend links TMDB's genre rather than one with the same name
    const request = withTmdbGenreIds(toEntryRequest(chosen), this.tmdb().genres);
    request.type = this.type();
    if (this.seasons().length && this.applySeasons()) {
      request.seasons = this.seasons().map((s) => ({ ...s }));
    }
    // TMDB's composer by its TMDB person id (step 15), so the backend links TMDB's composer
    const composerRow = this.rows().find((r) => r.field.key === 'composer');
    const pickedComposer = this.composers()[this.composerChoice()];
    if (composerRow?.applied && pickedComposer?.tmdbPersonId !== undefined) {
      delete request.composer;
      request.tmdbComposerId = pickedComposer.tmdbPersonId;
    }
    // TMDB's directors or creators (step 20) by their TMDB person ids, the ticked ones in TMDB's order
    for (const row of this.rows().filter((r) => r.kind === 'reference-list' && r.applied)) {
      const key = row.field.key;
      if (isFilmmakerKey(key)) {
        sendTicked(request, key, this.tickedOf(key));
      }
    }
    // TMDB's studios and networks (step 21) by their TMDB ids, the ticked ones in TMDB's order
    for (const row of this.rows().filter((r) => r.kind === 'label-list' && r.applied)) {
      const key = row.field.key;
      if (isCompanyKey(key)) {
        sendCompanies(request, key, this.tickedCompaniesOf(key));
      }
    }
    if (this.picks().length) {
      request.addCast = this.picks();
    }
    // step 34: the ticked keywords, linked as tags by name
    sendKeywords(request, tickedNames(this.keywords(), this.keywordTicks()));
    // Watched: the day it was last watched, logged by the backend with the create
    if (this.watched()) {
      request.lastWatchedOn = this.lastWatched();
    }
    this.options()?.addTo(request);
    if (this.collections() && this.collectionIds().length) {
      request.collectionIds = [...this.collectionIds()];
    }
    this.checked.emit({
      request,
      card: this.card(),
      start: start && 'progress' in start ? start.progress : null,
      ...(shorts.links.length ? { shorts: shorts.links } : {}),
    });
    return true;
  }
}

function kindOf(field: FieldDef): RowKind {
  if (field.key === 'status') {
    return 'status';
  }
  if (field.key === 'posterPath') {
    return 'poster';
  }
  switch (field.widget) {
    case 'chips':
      return isCompanyKey(field.key) ? 'label-list' : 'chips';
    case 'reference':
      return 'reference';
    case 'reference-list':
      return 'reference-list';
    case 'trailer':
      return 'trailer';
    default:
      return 'value';
  }
}
