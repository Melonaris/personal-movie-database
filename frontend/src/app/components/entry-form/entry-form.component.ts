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
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { Collection } from '../../models/collection.model';
import { EntryRequest, FieldErrors } from '../../models/entry.model';
import { EntryType, FieldDef, FieldValue } from '../../models/field.model';
import { Label, LabelKind } from '../../models/label.model';
import { readableErrors } from '../../utils/api-error';
import { isEntryOption } from '../../utils/entry-options';
import {
  COLLECTIONS_KEY,
  chosenProblems,
  collectionsErrorLine,
  withoutCollectionErrors,
} from '../../utils/entry-collections';
import { validateFieldValue } from '../../utils/field-format';
import { focusFirstError } from '../../utils/first-error-focus';
import { ShortPreviewRequest, ShortTitle } from '../../models/short.model';
import { ShortsInputComponent } from '../shorts-input/shorts-input.component';
import { MISSING, appliesTo, known, toEntryRequest } from '../../utils/field-values';
import { CheckStatus, LAST_WATCHED_DEFAULT, lastWatchedProblem, statusOptionsFor } from '../../utils/add-status';
import { START_TEXT, StartProgress, startProgressOf } from '../../utils/watch-format';
import { EntryCollectionsComponent } from '../entry-collections/entry-collections.component';
import { EntryOptionsComponent } from '../entry-options/entry-options.component';
import { LabelChipsComponent } from '../label-chips/label-chips.component';
import { ReferenceInputComponent } from '../reference-input/reference-input.component';
import { SegmentedControlComponent } from '../segmented-control/segmented-control.component';
import { LastWatchedComponent } from '../last-watched/last-watched.component';
import { StartProgressComponent } from '../start-progress/start-progress.component';
import { TrailerInputComponent } from '../trailer-input/trailer-input.component';
import { ValueOrUnknownComponent } from '../value-or-unknown/value-or-unknown.component';

/** Shown for a field the create form still needs. */
export const NEEDS_VALUE_OR_UNKNOWN = 'needs a value or must be marked unknown';

/** What a create (Add by hand) emits: the request (status Watchlist for Watching) and where a watchthrough starts. */
export interface CreatedEntry {
  request: EntryRequest;
  start: StartProgress | null;
  /** The links of the Shorts row, added to the entry after the create; absent without any. */
  shorts?: string[];
}

/**
 * A request for tag, genre, studio or network suggestions (or composer and filmmaker ones); the page answers it through
 * `tagSuggestions` / `genreSuggestions` / `studioSuggestions` / ....
 */
export interface LabelSearch {
  kind: LabelKind;
  query: string;
}

/**
 * The edit form, generated from the field list (/api/fields, passed in by the page): one "value or unknown" input per
 * editable field that applies to the type (chips for tags, genres and (step 21) studios and networks, a name with suggestions for the composer,
 * chips that can be moved for a movie's directors or a series' creators, step 20). A new field in the backend shows up here
 * without a frontend change.
 *
 * - create (Add by hand, step 18.11, plan.md → Feature 9 "Add dialog" 5): every applicable field that needs input must
 *   be filled or marked unknown before saving; the status is the sliding Watchlist · Watching · Watched control (Watchlist by default, Watching only for a
 *   series, with Season and Episode inputs, S1E1 by default, decision U7; Watched with the required Last watched date,
 *   1 January 2000 by default, sent as `lastWatchedOn`) and the result is emitted as `created`
 *   (the request plus where the watchthrough starts), not as `saved`
 * - edit: only changed fields are sent; clearing a field is allowed (it becomes an open task)
 * - the entry options (`EntryOptionsComponent`) add their part to the request; not with `only` (the quick fill)
 *
 * Every field is a row in the Check step's style: label (96 px) · input, with the Unknown tick at the input's right end
 * (no switch column); below 600 px the label goes above the input. The same rows serve the entry page's edit form and
 * the quick fill (`only`).
 *
 * Inputs and outputs only: the page loads the fields and answers label searches.
 */
@Component({
  selector: 'app-entry-form',
  imports: [ShortsInputComponent, ValueOrUnknownComponent, LabelChipsComponent, ReferenceInputComponent, TrailerInputComponent, EntryOptionsComponent, EntryCollectionsComponent, SegmentedControlComponent, StartProgressComponent, LastWatchedComponent, MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './entry-form.component.html',
  styleUrl: './entry-form.component.scss',
})
export class EntryFormComponent {
  /** All fields from /api/fields. */
  readonly fields = input<FieldDef[]>([]);
  readonly type = input.required<EntryType>();
  readonly initial = input<Record<string, FieldValue>>({});
  readonly creating = input(false);
  /** The entry being edited (the entry options start from it); null when creating. */
  readonly source = input<unknown>(null);
  readonly tagLabels = input<Label[]>([]);
  readonly genreLabels = input<Label[]>([]);
  readonly tagSuggestions = input<Label[]>([]);
  readonly genreSuggestions = input<Label[]>([]);
  /** The entry's studios and networks (step 21, for their badges) and their suggestions. */
  readonly studioLabels = input<Label[]>([]);
  readonly networkLabels = input<Label[]>([]);
  readonly studioSuggestions = input<Label[]>([]);
  readonly networkSuggestions = input<Label[]>([]);
  /** Composer suggestions (step 15) for the last `labelSearch` of kind `composer`. */
  readonly composerSuggestions = input<Label[]>([]);
  /** Director and creator suggestions (step 20) for the last `labelSearch` of kind `filmmaker`. */
  readonly filmmakerSuggestions = input<Label[]>([]);
  readonly serverErrors = input<FieldErrors>({});
  readonly busy = input(false);
  /**
   * Creating in the add dialog (step 28.11): every collection the session sees, for the collections row; null for no
   * row (collection mode, and every other use of the form). The chosen ones go into the request as `collectionIds`.
   */
  readonly collections = input<Collection[] | null>(null);
  /** Only these field keys (e.g. a task's missing fields in the quick-fill); null = every editable field. */
  readonly only = input<string[] | null>(null);
  readonly cancelLabel = input('Cancel');
  /** The create's submit label (Add by hand goes on to the Preview with Next, step 28.17); null = Create / Save. */
  readonly submitLabel = input<string | null>(null);
  /** Save and Cancel above the fields instead of below them (the entry screen's edit form). */
  readonly actionsFirst = input(false);

  /** The edit form's changed fields, or the quick fill's values (not emitted when creating). */
  readonly saved = output<EntryRequest>();
  /** Create: the new entry's request and the start of its watchthrough (Add by hand). */
  readonly created = output<CreatedEntry>();
  readonly cancelled = output<void>();
  readonly labelSearch = output<LabelSearch>();
  /** What the add dialog knows about the shorts' titles, by key. */
  readonly shortTitles = input<Readonly<Record<string, ShortTitle>>>({});
  /** A short's title is wanted. */
  readonly shortLookup = output<string>();
  /** A short to play; the page opens it. */
  readonly shortPreview = output<ShortPreviewRequest>();
  /** The key of the trailer link as typed (step 16), to play without saving; the page opens the overlay. */
  readonly trailerPreview = output<string>();

  protected readonly values = signal<Record<string, FieldValue>>({});

  /** The entry's labels of a chips field (their badges). */
  protected labelsFor(key: string): Label[] {
    return key === 'genre' ? this.genreLabels() : key === 'studio' ? this.studioLabels() : key === 'network' ? this.networkLabels() : this.tagLabels();
  }

  /** The suggestions of a chips field. */
  protected suggestionsFor(key: string): Label[] {
    return key === 'genre'
      ? this.genreSuggestions()
      : key === 'studio'
        ? this.studioSuggestions()
        : key === 'network'
          ? this.networkSuggestions()
          : this.tagSuggestions();
  }

  /** The suggestion kind of a chips field. */
  protected kindFor(key: string): LabelKind {
    return key === 'genre' || key === 'studio' || key === 'network' ? key : 'tag';
  }
  protected readonly localErrors = signal<FieldErrors>({});
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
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
  /** The collections row shows: creating, with the collections given. */
  protected readonly collectionsRow = computed(() => (this.creating() ? this.collections() : null));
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
  /** Create: Watching is picked (a series only); it is saved as Watchlist, the watchthrough starts after the create. */
  protected readonly watching = signal(false);
  /** Create: the Season and Episode inputs as typed (with Watching only). */
  protected readonly startSeason = signal<string>(START_TEXT.season);
  protected readonly startEpisode = signal<string>(START_TEXT.episode);
  /** Create: the Last watched input as typed (with Watched only; 1 January 2000 by default). */
  protected readonly lastWatched = signal<string>(LAST_WATCHED_DEFAULT);
  protected readonly statusOptions = computed(() => statusOptionsFor(this.type()));
  /** Create: the status control's value. */
  protected readonly status = computed<CheckStatus>(() => {
    if (this.watching()) {
      return 'WATCHING';
    }
    const v = this.valueOf('status');
    return v.state === 'KNOWN' && v.value === 'WATCHED' ? 'WATCHED' : 'WANT_TO_WATCH';
  });
  /** Create: the Last watched input shows (Watched is picked). */
  protected readonly watched = computed(() => this.creating() && this.status() === 'WATCHED');

  /** Editable fields of the type, except `type` (fixed) and the entry options; only `only` if given. */
  readonly formFields = computed<FieldDef[]>(() => {
    const only = this.only();
    return this.fields().filter(
      (f) =>
        appliesTo(f, this.type()) &&
        !f.readOnly &&
        f.key !== 'type' &&
        !isEntryOption(f) &&
        (only === null || only.includes(f.key)),
    );
  });

  protected readonly generalError = computed(() => {
    const errors = this.serverErrors();
    const known = new Set(this.formFields().map((f) => f.key));
    const other = Object.entries(withoutCollectionErrors(errors)).filter(([k]) => !known.has(k));
    return other.length ? readableErrors(Object.fromEntries(other)).join(' ') : null;
  });

  constructor() {
    effect(() => {
      this.values.set({ ...this.initial() });
      this.localErrors.set({});
    });
    // decision U7: Watching is there for a series only; when the type changes to a movie, Watchlist is picked
    effect(() => {
      if (this.type() !== 'SERIES' && this.watching()) {
        this.watching.set(false);
      }
    });
  }

  protected valueOf(key: string): FieldValue {
    return this.values()[key] ?? this.startValue(key);
  }

  /** What a field holds before anything is typed: when creating, Watchlist. */
  private startValue(key: string): FieldValue {
    return this.creating() && key === 'status' ? known('WANT_TO_WATCH') : MISSING;
  }

  protected setStatus(status: CheckStatus): void {
    this.watching.set(status === 'WATCHING');
    this.set('status', known(status === 'WATCHING' ? 'WANT_TO_WATCH' : status));
  }

  protected setStartSeason(text: string): void {
    this.startSeason.set(text);
    this.clearError('status');
  }

  protected setStartEpisode(text: string): void {
    this.startEpisode.set(text);
    this.clearError('status');
  }

  protected setLastWatched(text: string): void {
    this.lastWatched.set(text);
    this.clearError('status');
  }

  set(key: string, value: FieldValue): void {
    this.values.update((v) => ({ ...v, [key]: value }));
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

  /** Whether a field differs from where the form started (step 28.16: the edit sheet asks before losing it). */
  isDirty(): boolean {
    return this.formFields().some((f) => !sameValue(this.valueOf(f.key), this.initial()[f.key] ?? this.startValue(f.key)));
  }

  /** Validates and emits the request; returns whether it was valid. */
  submit(): boolean {
    const errors: FieldErrors = {};
    const start =
      this.creating() && this.watching() ? startProgressOf([], this.startSeason(), this.startEpisode()) : null;
    if (start && 'problem' in start) {
      errors['status'] = start.problem;
    }
    const lastWatchedError = this.watched() ? lastWatchedProblem(this.lastWatched()) : null;
    if (lastWatchedError) {
      errors['status'] = lastWatchedError;
    }
    for (const f of this.formFields()) {
      const v = this.valueOf(f.key);
      const message = validateFieldValue(f, v);
      if (errors[f.key]) {
        continue;
      }
      if (message) {
        errors[f.key] = message;
      } else if (this.creating() && f.needsInput && v.state === 'MISSING') {
        errors[f.key] = `${f.label} ${NEEDS_VALUE_OR_UNKNOWN}`;
      }
    }
    const row = this.collectionsRow();
    const misfits = row ? chosenProblems(row, this.collectionIds(), this.optionsPart()) : null;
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
    const changed: Record<string, FieldValue> = {};
    for (const f of this.formFields()) {
      const v = this.valueOf(f.key);
      if (this.creating() ? v.state !== 'MISSING' : !sameValue(v, this.initial()[f.key] ?? MISSING)) {
        changed[f.key] = v;
      }
    }
    const request = toEntryRequest(changed);
    if (this.creating()) {
      request.type = this.type();
    }
    // Watched: the day it was last watched, logged by the backend with the create
    if (this.watched()) {
      request.lastWatchedOn = this.lastWatched();
    }
    this.options()?.addTo(request);
    if (this.collectionsRow() && this.collectionIds().length) {
      request.collectionIds = [...this.collectionIds()];
    }
    if (this.creating()) {
      this.created.emit({
        request,
        start: start && 'progress' in start ? start.progress : null,
        ...(shorts.links.length ? { shorts: shorts.links } : {}),
      });
    } else {
      this.saved.emit(request);
    }
    return true;
  }
}

function sameValue(a: FieldValue, b: FieldValue): boolean {
  return JSON.stringify(a) === JSON.stringify(b);
}
