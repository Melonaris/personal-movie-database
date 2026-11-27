import { CompanyKind, CompanyListItem } from '../models/company.model';

/** One item of a studio's or network's menu: its text, and what to save when it is picked (`LabelOptionsService.save`). */
export interface CompanyMenuOption {
  label: string;
  change: object;
}

/** The menu items of a studio or network: none in the normal build (no menu at all there). */
export function companyMenuOptions(_item: CompanyListItem, _kind: CompanyKind): CompanyMenuOption[] {
  return [];
}

/** The item after a saved change: unchanged in the normal build, which never saves one. */
export function withCompanyChange(item: CompanyListItem, _change: object): CompanyListItem {
  return item;
}
