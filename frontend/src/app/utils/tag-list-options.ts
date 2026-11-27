import { TagListItem } from '../models/tag.model';
import { ParamSource } from './library-query';

/** The list options of the Tags page that the URL carries. The normal build has none. */
export function listOptionParams(_url: ParamSource): Record<string, string> {
  return {};
}

/** The items the list options leave in view. The normal build leaves every item. */
export function filterListOptions(items: TagListItem[], _params: Readonly<Record<string, string>>): TagListItem[] {
  return items;
}
