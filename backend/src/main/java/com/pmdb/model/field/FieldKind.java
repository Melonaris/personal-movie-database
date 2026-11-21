package com.pmdb.model.field;

/** Where a field's value lives. */
public enum FieldKind {
	/** a column on {@code entry}, declared with {@code @EntryField} */
	COLUMN,
	/** a link table (tags, genres), registered by hand */
	JOIN,
	/** read-only, computed from other tables, registered by hand; has no field_definition row */
	COMPUTED,
	/**
	 * search-only (step 13, decision D2: {@code actor}), registered by hand: only a search condition; no value of the
	 * entry, no field state, no task, no field_definition row, not in forms, export or sorting
	 */
	SEARCH
}
