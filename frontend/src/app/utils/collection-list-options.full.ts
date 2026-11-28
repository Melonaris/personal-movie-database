import { Collection } from '../models/collection.model';
import { ParamSource } from './library-query';

/** The URL parameter of the Only hidden option, and its value while on (the Genres page's `hidden=1`). */
const ONLY_HIDDEN = 'hidden';
const ON = '1';

/** The list options of the Collections page that the URL carries: `hidden=1` while Only hidden is on. */
export function listOptionParams(url: ParamSource): Record<string, string> {
  return url.get(ONLY_HIDDEN) === ON ? { [ONLY_HIDDEN]: ON } : {};
}

/**
 * The collections the list options leave in view: only the hidden ones while Only hidden is on, shown flat (a hidden
 * collection's parents are hidden too, so the Top level / All choice still applies to the page's own filter).
 */
export function filterListOptions(items: Collection[], params: Readonly<Record<string, string>>): Collection[] {
  if (params[ONLY_HIDDEN] !== ON) return items;
  return items.filter((item) => (item as { hidden?: unknown }).hidden === true);
}
