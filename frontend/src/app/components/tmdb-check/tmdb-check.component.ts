import { ChangeDetectionStrategy, Component, computed, effect, input, output, signal, untracked, viewChild } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { CastPick } from '../../models/cast.model';
import { EntryRequest, FieldErrors } from '../../models/entry.model';
import { FieldDef, FieldValue } from '../../models/field.model';
import { Label } from '../../models/label.model';
import { TmdbValues } from '../../models/tmdb.model';
import { readableErrors } from '../../utils/api-error';
import { isEntryOption } from '../../utils/entry-options';
import { formatFieldValue, inputText, validateFieldValue } from '../../utils/field-format';
import { MISSING, UNKNOWN, appliesTo, known, toEntryRequest, unknownWhenEmpty } from '../../utils/field-values';
import { posterUrl, seasonsSummary, tmdbValueOf, withTmdbGenreIds } from '../../utils/tmdb-values';
import { CastPickerComponent } from '../cast-picker/cast-picker.component';
import { EntryCard } from '../entry-card/entry-card.component';
import { LabelSearch, NEEDS_VALUE_OR_UNKNOWN } from '../entry-form/entry-form.component';
import { EntryOptionsComponent } from '../entry-options/entry-options.component';
import { LabelChipsComponent } from '../label-chips/label-chips.component';
import { ReferenceInputComponent } from '../reference-input/reference-input.component';
import { SegmentedControlComponent, SegmentedOption } from '../segmented-control/segmented-control.component';
import { ToggleSwitchComponent } from '../toggle-switch/toggle-switch.component';
import { TrailerInputComponent } from '../trailer-input/trailer-input.component';
import { ValueOrUnknownComponent } from '../value-or-unknown/value-or-unknown.component';

/** The Check step's status choice: Watching (series only, decision U7) is saved as Watchlist plus a watchthrough. */
export type CheckStatus = 'WANT_TO_WATCH' | 'WATCHING' | 'WATCHED';

/**
 * Watchlist · Watching · Watched (the library's order). Watching is not present yet: step 18.10 makes it present for
 * a series (the same `present` mechanism as the library's quick filter).
 */
export const STATUS_OPTIONS: SegmentedOption<CheckStatus>[] = [
  { value: 'WANT_TO_WATCH', label: 'Watchlist' },
  { value: 'WATCHING', label: 'Watching', present: false },
  { value: 'WATCHED', label: 'Watched' },
];

/** How a row's value cell is drawn. */
type RowKind = 'status' | 'chips' | 'reference' | 'trailer' | 'poster' | 'value';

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
 * saving, as with every create; an empty rating is Unknown (decision U8).
 *
 * The status is the sliding Watchlist · Watching · Watched control (Watchlist by default). Genres have no switch:
 * chips prefilled with TMDB's, suggestions from the page (the session's genres) plus TMDB's not chosen yet; TMDB's go
 * back by TMDB id. The trailer has the switch and Preview (TMDB's or the typed link), or just the Unknown tick when TMDB
 * has none. Seasons of a series are one row with a switch; the composer offers TMDB's candidates as a choice when
 * there are several and is sent by TMDB person id (`tmdbComposerId`). The Cast (step 13) offers TMDB's first 20 actors
 * in two columns with their photos on request (decision U9); the ticked roles go into the same create as `addCast`,
 * nothing is ticked by default. The entry options start from the preview and over again for each new title.
 *
 * Saves nothing itself: emits the EntryRequest for a normal create (until step 18.10 straight from its button; then
 * it goes to the Preview step). Inputs and outputs only.
 */
@Component({
  selector: 'app-tmdb-check',
  imports: [
    MatButtonModule,
    ValueOrUnknownComponent,
    LabelChipsComponent,
    ReferenceInputComponent,
    TrailerInputComponent,
    EntryOptionsComponent,
    CastPickerComponent,
    SegmentedControlComponent,
    ToggleSwitchComponent,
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
  /** Composer suggestions (step 15) for the last `labelSearch` of kind `composer`. */
  readonly composerSuggestions = input<Label[]>([]);
  readonly serverErrors = input<FieldErrors>({});
  readonly busy = input(false);

  readonly saved = output<EntryRequest>();
  readonly cancelled = output<void>();
  readonly labelSearch = output<LabelSearch>();
  /** A trailer key to play (step 16): TMDB's, or the overwrite link as typed; the page opens the overlay. */
  readonly trailerPreview = output<string>();

  protected readonly statusOptions = STATUS_OPTIONS;
  /** Switches turned off (key → false). */
  protected readonly apply = signal<Record<string, boolean>>({});
  /** The user's own values (overwrites, and fields TMDB doesn't provide). */
  protected readonly own = signal<Record<string, FieldValue>>({});
  readonly status = signal<CheckStatus>('WANT_TO_WATCH');
  protected readonly applySeasons = signal(true);
  /** The roles ticked in the Cast section (step 13), sent as `addCast`. */
  protected readonly picks = signal<CastPick[]>([]);
  protected readonly localErrors = signal<FieldErrors>({});
  /** The last typed genre text, to offer TMDB's genres that match it. */
  private readonly genreQuery = signal('');
  /** TMDB's composer candidates (step 15) and the chosen one's index (the first by default). */
  protected readonly composers = computed(() => this.tmdb().composers ?? []);
  protected readonly composerChoice = signal(0);
  private readonly options = viewChild(EntryOptionsComponent);

  protected readonly type = computed(() => this.tmdb().type);
  protected readonly seasons = computed(() => (this.type() === 'SERIES' ? (this.tmdb().seasons ?? []) : []));
  protected readonly seasonsText = computed(() => seasonsSummary(this.seasons()));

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

  /** The finished entry as a card (for the Preview step of 18.10). */
  readonly card = computed<EntryCard>(() => {
    const v = this.effective();
    const fields = new Map(this.formFields().map((f) => [f.key, f]));
    const text = (key: string): string | undefined => {
      const f = fields.get(key);
      const value = v[key];
      return f && value?.state === 'KNOWN' ? formatFieldValue(f, value) : undefined;
    };
    const names = (key: string): string[] => {
      const value = v[key];
      return value?.state === 'KNOWN' && Array.isArray(value.value) ? (value.value as string[]) : [];
    };
    const release = v['releaseDate'];
    const year = release?.state === 'KNOWN' ? Number(String(release.value).slice(0, 4)) : undefined;
    const poster = v['posterPath'];
    return {
      type: this.type(),
      title: text('title') ?? '',
      year: Number.isFinite(year) ? year : undefined,
      status: text('status'),
      runtime: text('runtimeMinutes'),
      airing: text('seriesStatus'),
      composer: text('composer'),
      seasons: this.seasons().length && this.applySeasons() ? this.seasonsText() : undefined,
      genres: names('genre'),
      tags: names('tag'),
      posterPath: poster?.state === 'KNOWN' ? String(poster.value) : undefined,
      description: text('description'),
    };
  });

  protected readonly generalError = computed(() => {
    const known = new Set(this.formFields().map((f) => f.key));
    const other = Object.entries(this.serverErrors()).filter(([k]) => !known.has(k));
    return other.length ? readableErrors(Object.fromEntries(other)).join(' ') : null;
  });

  constructor() {
    // a new TMDB title starts over: every switch on, TMDB's genres chosen, the rating Unknown (U8), Watchlist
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
        this.applySeasons.set(true);
        this.picks.set([]);
        this.composerChoice.set(0);
        this.genreQuery.set('');
        this.localErrors.set({});
      });
    });
  }

  /** The value a row stands for: TMDB's while its switch is on, else one's own (an empty rating is Unknown, U8). */
  protected valueFor(row: CheckRow): FieldValue {
    if (row.kind === 'status') {
      const status = this.status();
      // decision U7: Watching is saved as Watchlist, the watchthrough is started after the create (step 18.10)
      return known(status === 'WATCHING' ? 'WANT_TO_WATCH' : status);
    }
    if (row.applied) {
      return row.tmdb!;
    }
    return this.own()[row.field.key] ?? (unknownWhenEmpty(row.field.key) ? UNKNOWN : MISSING);
  }

  protected isUnknownWhenEmpty(field: FieldDef): boolean {
    return unknownWhenEmpty(field.key);
  }

  protected tmdbPoster(row: CheckRow): string | null {
    return row.tmdb?.state === 'KNOWN' && typeof row.tmdb.value === 'string' ? posterUrl(row.tmdb.value, 'w92') : null;
  }

  setStatus(status: CheckStatus): void {
    this.status.set(status);
    this.clearError('status');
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

  protected chooseComposer(event: Event): void {
    this.composerChoice.set(Number((event.target as HTMLSelectElement).value));
  }

  protected searchLabels(field: FieldDef, query: string): void {
    if (field.key === 'genre') {
      this.genreQuery.set(query);
    }
    this.labelSearch.emit({ kind: field.key === 'genre' ? 'genre' : 'tag', query });
  }

  /** Validates and emits the create request; returns whether it was valid. */
  submit(): boolean {
    const values = this.effective();
    const errors: FieldErrors = {};
    for (const f of this.formFields()) {
      const v = values[f.key] ?? MISSING;
      const message = validateFieldValue(f, v);
      if (message) {
        errors[f.key] = message;
      } else if (f.needsInput && v.state === 'MISSING') {
        errors[f.key] = `${f.label} ${NEEDS_VALUE_OR_UNKNOWN}`;
      }
    }
    this.localErrors.set(errors);
    if (Object.keys(errors).length) {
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
    if (this.picks().length) {
      request.addCast = this.picks();
    }
    this.options()?.addTo(request);
    this.saved.emit(request);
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
      return 'chips';
    case 'reference':
      return 'reference';
    case 'trailer':
      return 'trailer';
    default:
      return 'value';
  }
}
