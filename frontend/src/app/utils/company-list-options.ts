import { CompanyListItem } from '../models/company.model';
import { ParamSource } from './library-query';

/** The list options of the Studios & Networks page that the URL carries. The normal build has none. */
export function listOptionParams(_url: ParamSource): Record<string, string> {
  return {};
}

/** The items the list options leave in view. The normal build leaves every item. */
export function filterListOptions(items: CompanyListItem[], _params: Readonly<Record<string, string>>): CompanyListItem[] {
  return items;
}
