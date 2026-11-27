import { EntryRequest } from '../models/entry.model';
import { FieldDef } from '../models/field.model';

/** Full build only: the `hidden` field (only full sessions get it from /api/fields) is the entry options' toggle. */
export function isEntryOption(field: FieldDef): boolean {
  return field.key === 'hidden';
}

/**
 * One extra checkbox item of the entry page's more menu (step 26, plan.md → Feature 18 "Hero"): its text, whether it
 * is on, and the request properties to save when it is picked.
 */
export interface EntryMenuOption {
  label: string;
  checked: boolean;
  change: EntryRequest;
}

/**
 * Full build only: the Hidden item of the entry page's more menu, offered when the session's field list has the
 * `hidden` field (only full sessions get it); it starts from the entry's `hidden` and saves the other value.
 */
export function entryMenuOptions(fields: FieldDef[], entry: unknown): EntryMenuOption[] {
  if (!fields.some(isEntryOption)) return [];
  const hidden = (entry as { hidden?: unknown } | null | undefined)?.hidden === true;
  return [{ label: 'Hidden', checked: hidden, change: { hidden: !hidden } as EntryRequest }];
}
