import { FieldDef } from '../models/field.model';

/** Full build only: the `hidden` field (only full sessions get it from /api/fields) is the entry options' toggle. */
export function isEntryOption(field: FieldDef): boolean {
  return field.key === 'hidden';
}
