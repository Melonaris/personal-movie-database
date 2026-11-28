import { Collection } from '../models/collection.model';
import { ParamSource } from './library-query';

/** The list options of the Collections page that the URL carries. The normal build has none. */
export function listOptionParams(_url: ParamSource): Record<string, string> {
  return {};
}

/** The collections the list options leave in view. The normal build leaves every one. */
export function filterListOptions(items: Collection[], _params: Readonly<Record<string, string>>): Collection[] {
  return items;
}
