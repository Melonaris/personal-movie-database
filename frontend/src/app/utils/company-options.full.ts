import { CompanyKind, CompanyListItem } from '../models/company.model';

/** One item of a studio's or network's menu: its text, and what to save when it is picked (`LabelOptionsService.save`). */
export interface CompanyMenuOption {
  label: string;
  change: object;
}

/** The Hide / Show item of a studio or network that carries `hidden` (only full sessions get it). */
export function companyMenuOptions(item: CompanyListItem, kind: CompanyKind): CompanyMenuOption[] {
  const hidden = (item.label as { hidden?: unknown }).hidden;
  return typeof hidden === 'boolean'
    ? [{ label: `${hidden ? 'Show' : 'Hide'} ${kind}`, change: { hidden: !hidden } }]
    : [];
}

/** The item with the saved change applied, so its card changes in place. */
export function withCompanyChange(item: CompanyListItem, change: object): CompanyListItem {
  return { ...item, label: { ...item.label, ...(change as Record<string, unknown>) } };
}
