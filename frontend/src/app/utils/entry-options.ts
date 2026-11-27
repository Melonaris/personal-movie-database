import { EntryRequest } from '../models/entry.model';
import { FieldDef } from '../models/field.model';

/**
 * Whether a field belongs to the entry options (`components/entry-options`) instead of the generated form inputs and
 * the detail rows. None in the normal build; the full build replaces this stand-in by `entry-options.full.ts`
 * (docs/architecture.md → "Normal and full build").
 */
export function isEntryOption(_field: FieldDef): boolean {
  return false;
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
 * The extra items of the entry page's more menu (none in this build). The hero renders each as a `mat-menu-item`
 * checkbox item with `app-entry-options` drawing its content, so Material's menu keyboard handling covers it.
 */
export function entryMenuOptions(_fields: FieldDef[], _entry: unknown): EntryMenuOption[] {
  return [];
}
