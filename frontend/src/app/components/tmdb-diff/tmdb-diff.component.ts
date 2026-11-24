import { ChangeDetectionStrategy, Component, computed, effect, input, output, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { CastChoice } from '../../models/cast.model';
import { Entry, EntryRequest } from '../../models/entry.model';
import { FieldDef, FieldValue } from '../../models/field.model';
import { TmdbDiff, TmdbFilmmaker } from '../../models/tmdb.model';
import { formatFieldValue } from '../../utils/field-format';
import { fieldValueOf, known, MISSING, toEntryRequest } from '../../utils/field-values';
import { seasonsSummary, tmdbValueOf, withTmdbGenreIds } from '../../utils/tmdb-values';
import { ToggleSwitchComponent } from '../toggle-switch/toggle-switch.component';
import { CastPickerComponent } from '../cast-picker/cast-picker.component';

/** One differing field (or the seasons) of the comparison screen. */
interface DiffRow {
  key: string;
  label: string;
  current: string;
  tmdb: string;
  /** What taking it over sets (not for `seasons`). */
  value?: FieldValue;
}

/** The Cast section before any change. */
const NO_CAST_CHANGE: CastChoice = { addCast: [], removeCast: [] };

/**
 * The comparison screen ("refresh from TMDB"): your current value vs. TMDB's for every field that differs (the backend
 * lists only those), seasons as a whole. Nothing is ticked by default; "Take over" emits an EntryRequest with just the
 * ticked values, for a normal update (taking a value also removes an unknown marker). A Cast section (step 13, also
 * when no field differs) offers TMDB's first 20 actors: the entry's roles start ticked (unticked ones go into the
 * same update as `removeCast`, review R60), newly ticked ones as `addCast`. With several TMDB composers (step 15) the
 * composer row offers them as a choice; the chosen one is sent by TMDB person id (`tmdbComposerId`). The director or
 * creator row (step 20) shows TMDB's candidates as checkboxes, the ones the entry already has ticked (by TMDB person
 * id, else by name ignoring case), else the first two; taking it over replaces the list with the ticked ones
 * (`tmdbDirectorIds` / `tmdbCreatorIds`). Inputs and outputs only.
 */
@Component({
  selector: 'app-tmdb-diff',
  imports: [MatButtonModule, CastPickerComponent, ToggleSwitchComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './tmdb-diff.component.html',
  styleUrl: './tmdb-diff.component.scss',
})
export class TmdbDiffComponent {
  readonly fields = input<FieldDef[]>([]);
  readonly entry = input.required<Entry>();
  readonly diff = input.required<TmdbDiff>();
  readonly busy = input(false);

  readonly take = output<EntryRequest>();
  readonly cancelled = output<void>();
  /** A trailer key to play (step 16): TMDB's or the entry's; the page opens the overlay. */
  readonly trailerPreview = output<string>();

  protected readonly selected = signal<ReadonlySet<string>>(new Set());
  /** The Cast section's changes (step 13, R60), sent as `addCast` / `removeCast` with the same save. */
  protected readonly castChoice = signal<CastChoice>(NO_CAST_CHANGE);
  /** TMDB's composer candidates (step 15) and the chosen one's index (the first by default). */
  protected readonly composers = computed(() => this.diff().tmdb.composers ?? []);
  protected readonly composerChoice = signal(0);
  /** The ticked TMDB person ids of the director / creator row (step 20), by field key. */
  protected readonly ticked = signal<Record<string, number[]>>({});
  protected readonly cast = computed(() => this.diff().cast ?? []);
  protected readonly nothingChosen = computed(
    () => this.selected().size === 0 && !this.castChoice().addCast.length && !this.castChoice().removeCast.length,
  );

  readonly rows = computed<DiffRow[]>(() => {
    const diff = this.diff();
    const entry = this.entry();
    const byKey = new Map(this.fields().map((f) => [f.key, f]));
    return diff.differing.map((key) => {
      if (key === 'seasons') {
        return {
          key,
          label: 'Seasons',
          current: seasonsSummary(diff.current.seasons),
          tmdb: seasonsSummary(diff.tmdb.seasons),
        };
      }
      const field = byKey.get(key);
      const chosen = this.composers()[this.composerChoice()];
      const names = this.listKey(key) ? this.tickedOf(key).map((c) => c.name) : [];
      const value =
        key === 'composer'
          ? chosen
            ? known(chosen.name)
            : undefined
          : this.listKey(key)
            ? names.length
              ? known(names)
              : undefined
            : tmdbValueOf(diff.tmdb, key);
      return {
        key,
        label: field?.label ?? key,
        current: field ? formatFieldValue(field, fieldValueOf(entry, key) ?? MISSING) || '–' : '–',
        tmdb: field && value ? formatFieldValue(field, value) : '–',
        value,
      };
    });
  });

  constructor() {
    // a new comparison starts with nothing ticked
    effect(() => {
      this.diff();
      untracked(() => {
        this.selected.set(new Set());
        this.castChoice.set(NO_CAST_CHANGE);
        this.composerChoice.set(0);
        this.ticked.set({
          director: startTicked(this.diff().tmdb.directors, this.diff().current.directors),
          creator: startTicked(this.diff().tmdb.creators, this.diff().current.creators),
        });
      });
    });
  }

  /** A director or creator row (step 20). */
  protected listKey(key: string): boolean {
    return key === 'director' || key === 'creator';
  }

  /** TMDB's directors or creators of the row, in TMDB's order. */
  protected candidatesOf(key: string): TmdbFilmmaker[] {
    return (key === 'director' ? this.diff().tmdb.directors : this.diff().tmdb.creators) ?? [];
  }

  private tickedOf(key: string): TmdbFilmmaker[] {
    const ticked = this.ticked()[key] ?? [];
    return this.candidatesOf(key).filter((c) => c.tmdbPersonId !== undefined && ticked.includes(c.tmdbPersonId));
  }

  protected isTicked(key: string, candidate: TmdbFilmmaker): boolean {
    return candidate.tmdbPersonId !== undefined && (this.ticked()[key] ?? []).includes(candidate.tmdbPersonId);
  }

  setTicked(key: string, candidate: TmdbFilmmaker, checked: boolean): void {
    const id = candidate.tmdbPersonId;
    if (id === undefined) {
      return;
    }
    this.ticked.update((t) => {
      const rest = (t[key] ?? []).filter((x) => x !== id);
      return { ...t, [key]: checked ? [...rest, id] : rest };
    });
  }

  protected checkboxEvent(event: Event): boolean {
    return (event.target as HTMLInputElement).checked;
  }

  protected chooseComposer(event: Event): void {
    this.composerChoice.set(Number((event.target as HTMLSelectElement).value));
  }

  isSelected(key: string): boolean {
    return this.selected().has(key);
  }

  toggle(key: string, checked: boolean): void {
    const next = new Set(this.selected());
    if (checked) {
      next.add(key);
    } else {
      next.delete(key);
    }
    this.selected.set(next);
  }

  /** Emits the update with the ticked values; returns whether anything was ticked. */
  submit(): boolean {
    const values: Record<string, FieldValue> = {};
    for (const row of this.rows()) {
      if (row.key !== 'seasons' && row.value && this.isSelected(row.key)) {
        values[row.key] = row.value;
      }
    }
    const request = toEntryRequest(values);
    if (values['genre']) {
      // TMDB's genres by their TMDB id
      withTmdbGenreIds(request, this.diff().tmdb.genres);
    }
    const chosen = this.composers()[this.composerChoice()];
    if (values['composer'] && chosen?.tmdbPersonId !== undefined) {
      // TMDB's composer by its TMDB person id (step 15)
      delete request.composer;
      request.tmdbComposerId = chosen.tmdbPersonId;
    }
    // TMDB's directors or creators (step 20): the ticked ones by TMDB person id, replacing the list
    for (const key of ['director', 'creator'] as const) {
      if (values[key]) {
        delete (request as Record<string, unknown>)[key === 'director' ? 'directors' : 'creators'];
        request[key === 'director' ? 'tmdbDirectorIds' : 'tmdbCreatorIds'] = this.tickedOf(key).map(
          (c) => c.tmdbPersonId!,
        );
      }
    }
    if (this.isSelected('seasons')) {
      request.seasons = (this.diff().tmdb.seasons ?? []).map((s) => ({ ...s }));
    }
    const { addCast, removeCast } = this.castChoice();
    if (addCast.length) {
      request.addCast = addCast;
    }
    if (removeCast.length) {
      request.removeCast = removeCast;
    }
    if (Object.keys(request).length === 0) {
      return false;
    }
    this.take.emit(request);
    return true;
  }
}

/**
 * The candidates the comparison row starts with ticked (step 20): those the entry already names (by TMDB person id,
 * else by name ignoring case, like the backend's comparison), else the first two.
 */
function startTicked(candidates: TmdbFilmmaker[] | undefined, mine: TmdbFilmmaker[] | undefined): number[] {
  const list = (candidates ?? []).filter((c) => c.tmdbPersonId !== undefined);
  const already = list.filter((c) =>
    (mine ?? []).some((m) =>
      m.tmdbPersonId !== undefined ? m.tmdbPersonId === c.tmdbPersonId : m.name.toLowerCase() === c.name.toLowerCase(),
    ),
  );
  return (already.length ? already : list.slice(0, 2)).map((c) => c.tmdbPersonId!);
}
