import { FieldDef } from '../models/field.model';

/**
 * Whether a field belongs to the entry options (`components/entry-options`) instead of the generated form inputs and
 * the detail rows. None in the normal build; the full build replaces this stand-in by `entry-options.full.ts`
 * (docs/architecture.md → "Normal and full build").
 */
export function isEntryOption(_field: FieldDef): boolean {
  return false;
}
