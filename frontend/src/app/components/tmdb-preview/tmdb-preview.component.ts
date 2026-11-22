import { ChangeDetectionStrategy, Component, computed, effect, input, output, signal, untracked, viewChild } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { CastPick } from '../../models/cast.model';
import { EntryRequest, FieldErrors } from '../../models/entry.model';
import { FieldDef, FieldValue } from '../../models/field.model';
import { Label } from '../../models/label.model';
import { TmdbValues } from '../../models/tmdb.model';
import { readableErrors } from '../../utils/api-error';
import { isEntryOption } from '../../utils/entry-options';
import { formatFieldValue, validateFieldValue } from '../../utils/field-format';
import { MISSING, appliesTo, known, toEntryRequest } from '../../utils/field-values';
import { posterUrl, seasonsSummary, tmdbValueOf, withTmdbGenreIds } from '../../utils/tmdb-values';
import { CastPickerComponent } from '../cast-picker/cast-picker.component';
import { EntryCard, EntryCardComponent } from '../entry-card/entry-card.component';
import { LabelSearch, NEEDS_VALUE_OR_UNKNOWN } from '../entry-form/entry-form.component';
import { EntryOptionsComponent } from '../entry-options/entry-options.component';
import { LabelChipsComponent } from '../label-chips/label-chips.component';
import { ReferenceInputComponent } from '../reference-input/reference-input.component';
import { TrailerInputComponent } from '../trailer-input/trailer-input.component';
import { ValueOrUnknownComponent } from '../value-or-unknown/value-or-unknown.component';

/** One row of the preview. */
interface PreviewRow {
  field: FieldDef;
  /** TMDB's value, or undefined when TMDB doesn't provide the field. */
  tmdb: FieldValue | undefined;
  tmdbText: string;
  applied: boolean;
}

/**
 * The preview ("blueprint") of a new entry from TMDB: one row per editable field of the type, with TMDB's value, an
 * "apply" checkbox (ticked by default) and, when unticked or when TMDB doesn't provide the field, the field's own
 * input to overwrite it (value or unknown). The status is always chosen here (TMDB doesn't provide it). Seasons of a
 * series are one row. A live card shows the finished entry. Like every create, each field that needs input must have
 * a value or be marked unknown before saving. The entry options start from the preview and over again for each new
 * title. A Cast section (step 13) offers TMDB's first 20 actors; the ticked roles go into the same create as
 * `addCast`, nothing is ticked by default. The composer row (step 15) offers TMDB's composers as a choice when there
 * are several and is sent by TMDB person id (`tmdbComposerId`).
 *
 * Saves nothing itself: emits the EntryRequest for a normal create. Inputs and outputs only.
 */
@Component({
  selector: 'app-tmdb-preview',
  imports: [
    MatButtonModule,
    MatCheckboxModule,
    ValueOrUnknownComponent,
    LabelChipsComponent,
    ReferenceInputComponent,
    TrailerInputComponent,
    EntryCardComponent,
    EntryOptionsComponent,
    CastPickerComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './tmdb-preview.component.html',
  styleUrl: './tmdb-preview.component.scss',
})
export class TmdbPreviewComponent {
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

  /** Unticked "apply" checkboxes (key → false). */
  protected readonly apply = signal<Record<string, boolean>>({});
  /** The user's own values (overwrites, and fields TMDB doesn't provide). */
  protected readonly own = signal<Record<string, FieldValue>>({});
  protected readonly applySeasons = signal(true);
  /** The roles ticked in the Cast section (step 13), sent as `addCast`. */
  protected readonly picks = signal<CastPick[]>([]);
  protected readonly localErrors = signal<FieldErrors>({});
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

  readonly rows = computed<PreviewRow[]>(() =>
    this.formFields().map((field) => {
      const chosen = this.composers()[this.composerChoice()];
      const tmdb = field.key === 'composer' ? (chosen ? known(chosen.name) : undefined) : tmdbValueOf(this.tmdb(), field.key);
      return {
        field,
        tmdb,
        tmdbText: tmdb ? formatFieldValue(field, tmdb) : '',
        applied: !!tmdb && this.apply()[field.key] !== false,
      };
    }),
  );

  /** The value each field will be saved with. */
  readonly effective = computed<Record<string, FieldValue>>(() => {
    const result: Record<string, FieldValue> = {};
    for (const row of this.rows()) {
      result[row.field.key] = row.applied ? row.tmdb! : (this.own()[row.field.key] ?? MISSING);
    }
    return result;
  });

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
    // a new TMDB title starts over: everything applied, nothing of one's own (the entry options start over by themselves)
    effect(() => {
      this.tmdb();
      untracked(() => {
        this.apply.set({});
        this.own.set({});
        this.applySeasons.set(true);
        this.picks.set([]);
        this.composerChoice.set(0);
        this.localErrors.set({});
      });
    });
  }

  protected posterSrc(path: unknown): string | null {
    return posterUrl(typeof path === 'string' ? path : null, 'w92');
  }

  protected tmdbPoster(row: PreviewRow): string | null {
    return row.tmdb?.state === 'KNOWN' ? this.posterSrc(row.tmdb.value) : null;
  }

  protected ownValue(key: string): FieldValue {
    return this.own()[key] ?? MISSING;
  }

  /** Ticks or unticks "apply". Unticking starts the own value from TMDB's, ready to be changed. */
  setApplied(row: PreviewRow, applied: boolean): void {
    this.apply.update((a) => ({ ...a, [row.field.key]: applied }));
    if (!applied && row.tmdb && !this.own()[row.field.key]) {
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
