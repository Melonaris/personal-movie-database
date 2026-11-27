import { Entry } from '../models/entry.model';
import { formatDuration } from './field-format';

/**
 * The fields the entry page's hero shows (step 26, plan.md → Feature 18 "Hero"): the overview, the runtime (movie) or
 * the seasons (series), and the status as its pill. The year is shown too, but the release date keeps its row on the
 * Overview tab (the hero has only the year).
 */
const HERO_FIELDS: readonly string[] = ['description', 'runtimeMinutes', 'seasonCount', 'status'];

/**
 * Whether the hero shows this field of the entry, so the Overview tab leaves its row out: only a known value. A value
 * that is unknown or missing (an open task among them) keeps its row there, with the needs-input styling.
 */
export function shownInHero(entry: Entry, key: string): boolean {
  return HERO_FIELDS.includes(key) && entry.fieldStates[key] === 'KNOWN';
}

/** One part of the hero's meta line: its text, and the field it shows (null for the year). */
export interface HeroMetaPart {
  key: string | null;
  text: string;
}

/** The hero's meta line before the status pill: the year, then the runtime (movie) or "3 seasons" (series). */
export function heroMeta(entry: Entry): HeroMetaPart[] {
  const parts: HeroMetaPart[] = [];
  const year = entry.releaseDate?.slice(0, 4);
  if (year) parts.push({ key: null, text: year });
  if (entry.type === 'MOVIE') {
    if (shownInHero(entry, 'runtimeMinutes') && entry.runtimeMinutes) {
      parts.push({ key: 'runtimeMinutes', text: formatDuration(entry.runtimeMinutes) });
    }
  } else if (shownInHero(entry, 'seasonCount') && entry.seasonCount) {
    const n = entry.seasonCount;
    parts.push({ key: 'seasonCount', text: `${n} ${n === 1 ? 'season' : 'seasons'}` });
  }
  return parts;
}
