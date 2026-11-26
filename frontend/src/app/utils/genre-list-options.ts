import { GenreListItem } from '../models/genre.model';
import { ParamSource } from './library-query';

/** The list options of the Genres page that the URL carries. The normal build has none. */
export function listOptionParams(_url: ParamSource): Record<string, string> {
  return {};
}

/** The items the list options leave in view. The normal build leaves every item. */
export function filterListOptions(items: GenreListItem[], _params: Readonly<Record<string, string>>): GenreListItem[] {
  return items;
}
