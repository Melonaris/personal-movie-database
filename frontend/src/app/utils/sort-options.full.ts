/** A sort option the library's select adds to its "Field" group, between Score and Composer. */
export interface ExtraSortOption {
  field: string;
  label: string;
  /** Starts descending when picked. */
  desc: boolean;
}

/** The full build's extra sort option: Hidden, hidden entries first. */
export const EXTRA_FIELD_SORTS: ExtraSortOption[] = [{ field: 'hidden', label: 'Hidden', desc: true }];
