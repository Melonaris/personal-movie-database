/** A sort option the library's select adds to its "Field" group, between Score and Composer. */
export interface ExtraSortOption {
  field: string;
  label: string;
  /** Starts descending when picked. */
  desc: boolean;
}

/** The normal build has no extra sort option (the full build adds the Hidden field, see `sort-options.full.ts`). */
export const EXTRA_FIELD_SORTS: ExtraSortOption[] = [];
