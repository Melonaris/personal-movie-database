import { GenreListItem } from '../models/genre.model';
import { ParamSource } from './library-query';

/** The URL parameter of the Only hidden option, and its value while on (the Actors page's `hidden=1`). */
const ONLY_HIDDEN = 'hidden';
const ON = '1';

/** The list options of the Genres page that the URL carries: `hidden=1` while Only hidden is on. */
export function listOptionParams(url: ParamSource): Record<string, string> {
  return url.get(ONLY_HIDDEN) === ON ? { [ONLY_HIDDEN]: ON } : {};
}

/** The items the list options leave in view: only the hidden genres while Only hidden is on. */
export function filterListOptions(items: GenreListItem[], params: Readonly<Record<string, string>>): GenreListItem[] {
  if (params[ONLY_HIDDEN] !== ON) return items;
  return items.filter((item) => (item.genre as { hidden?: unknown }).hidden === true);
}
