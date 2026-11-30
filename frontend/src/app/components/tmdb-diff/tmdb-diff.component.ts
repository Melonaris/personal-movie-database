import { ChangeDetectionStrategy, Component, computed, effect, input, output, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { CastChoice } from '../../models/cast.model';
import { Entry, EntryRequest } from '../../models/entry.model';
import { FieldDef, FieldValue } from '../../models/field.model';
import { TmdbCompany, TmdbDiff, TmdbFilmmaker } from '../../models/tmdb.model';
import { formatFieldValue } from '../../utils/field-format';
import { fieldValueOf, known, MISSING, toEntryRequest } from '../../utils/field-values';
import { seasonsSummary, tmdbValueOf, withTmdbGenreIds } from '../../utils/tmdb-values';
import { alreadyNamed, candidatesOf, checkedOf, isFilmmakerKey, isTicked, sendTicked, tickedOf, toggled } from '../../utils/filmmaker-ticks';
import {
  alreadyCarried,
  companiesOf,
  companyToggled,
  isCompanyKey,
  isCompanyTicked,
  sendCompanies,
  tickedCompanies,
} from '../../utils/company-ticks';
import { ToggleSwitchComponent } from '../toggle-switch/toggle-switch.component';
import { CastPickerComponent } from '../cast-picker/cast-picker.component';
import { KeywordChipsComponent, KeywordToggle } from '../keyword-chips/keyword-chips.component';
import { firstTicked, keywordToggled, sendKeywords, tickedNames } from '../../utils/keyword-ticks';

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
 * (`tmdbDirectorIds` / `tmdbCreatorIds`). The studio and (series) network rows (step 21) work the same way, the ones
 * the entry already has ticked, else only the first (`tmdbStudioIds` / `tmdbNetworkIds`). A Keywords section (step 34,
 * also when no field differs) offers TMDB's keywords the entry doesn't carry as a tag yet as `app-keyword-chips`: the
 * first 15 ticked, the rest behind "Show more" unticked; the ticked names go into the same update as `addTags`, so they
 * count as chosen. Inputs and outputs only.
 */
@Component({
  selector: 'app-tmdb-diff',
  imports: [MatButtonModule, CastPickerComponent, ToggleSwitchComponent, KeywordChipsComponent],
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
  /** The ticked TMDB ids of the studio / network row (step 21), by field key. */
  protected readonly companyTicks = signal<Record<string, number[]>>({});
  protected readonly cast = computed(() => this.diff().cast ?? []);
  /** TMDB's keywords the entry doesn't carry yet (step 34) and the ticked ones' ids. */
  protected readonly keywords = computed(() => this.diff().keywords ?? []);
  protected readonly keywordTicks = signal<number[]>([]);
  protected readonly nothingChosen = computed(
    () =>
      this.selected().size === 0 &&
      !this.castChoice().addCast.length &&
      !this.castChoice().removeCast.length &&
      !tickedNames(this.keywords(), this.keywordTicks()).length,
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
      const names = this.listKey(key)
        ? this.tickedOf(key).map((c) => c.name)
        : this.companyKey(key)
          ? this.tickedCompaniesOf(key).map((c) => c.name)
          : [];
      const value =
        key === 'composer'
          ? chosen
            ? known(chosen.name)
            : undefined
          : this.listKey(key) || this.companyKey(key)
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
        // step 34: TMDB's first keywords start ticked; the user clicks away the ones they don't want
        this.keywordTicks.set(firstTicked(this.diff().keywords));
        this.composerChoice.set(0);
        this.ticked.set({
          director: alreadyNamed(this.diff().tmdb.directors, this.diff().current.directors),
          creator: alreadyNamed(this.diff().tmdb.creators, this.diff().current.creators),
        });
        this.companyTicks.set({
          studio: alreadyCarried(this.diff().tmdb.studios, this.diff().current.studios),
          network: alreadyCarried(this.diff().tmdb.networks, this.diff().current.networks),
        });
      });
    });
  }

  /** A director or creator row (step 20). */
  protected readonly listKey = isFilmmakerKey;

  /** TMDB's directors or creators of the row, in TMDB's order. */
  protected candidatesOf(key: string): TmdbFilmmaker[] {
    return candidatesOf(this.diff().tmdb, key);
  }

  private tickedOf(key: string): TmdbFilmmaker[] {
    return tickedOf(this.candidatesOf(key), this.ticked()[key] ?? []);
  }

  protected isTicked(key: string, candidate: TmdbFilmmaker): boolean {
    return isTicked(candidate, this.ticked()[key] ?? []);
  }

  setTicked(key: string, candidate: TmdbFilmmaker, checked: boolean): void {
    this.ticked.update((t) => ({ ...t, [key]: toggled(t[key] ?? [], candidate, checked) }));
  }

  protected readonly checkedOf = checkedOf;

  /** A studio or network row (step 21). */
  protected readonly companyKey = isCompanyKey;

  /** TMDB's studios or networks of the row, in TMDB's order. */
  protected companiesOf(key: string): TmdbCompany[] {
    return companiesOf(this.diff().tmdb, key);
  }

  private tickedCompaniesOf(key: string): TmdbCompany[] {
    return tickedCompanies(this.companiesOf(key), this.companyTicks()[key] ?? []);
  }

  protected isCompanyTicked(key: string, candidate: TmdbCompany): boolean {
    return isCompanyTicked(candidate, this.companyTicks()[key] ?? []);
  }

  setCompanyTicked(key: string, candidate: TmdbCompany, checked: boolean): void {
    this.companyTicks.update((t) => ({ ...t, [key]: companyToggled(t[key] ?? [], candidate, checked) }));
  }

  /** A keyword chip was clicked (step 34). */
  setKeywordTicked(toggle: KeywordToggle): void {
    this.keywordTicks.update((t) => keywordToggled(t, toggle.keyword, toggle.ticked));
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
        sendTicked(request, key, this.tickedOf(key));
      }
    }
    // TMDB's studios or networks (step 21): the ticked ones by TMDB id, replacing the visible list
    for (const key of ['studio', 'network'] as const) {
      if (values[key]) {
        sendCompanies(request, key, this.tickedCompaniesOf(key));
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
    // step 34: the ticked keywords, added as tags by name
    sendKeywords(request, tickedNames(this.keywords(), this.keywordTicks()));
    if (Object.keys(request).length === 0) {
      return false;
    }
    this.take.emit(request);
    return true;
  }
}

