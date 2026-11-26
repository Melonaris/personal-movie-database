package com.pmdb.model.field;

/** Where a field's value lives. */
public enum FieldKind {
	/** a column on {@code entry}, declared with {@code @EntryField} */
	COLUMN,
	/** a link table (tags, genres), registered by hand */
	JOIN,
	/**
	 * a foreign key on {@code entry} to one row of another table, named by its name (step 15: {@code composer}),
	 * registered by hand; stored, KNOWN or MISSING, never unknown
	 */
	REFERENCE,
	/**
	 * an ordered list of rows of another table, named by their names (step 20: {@code director} of movies,
	 * {@code creator} of series; link tables with a position), registered by hand; stored, KNOWN
	 * when the list has a name, else MISSING, never unknown, not sortable
	 */
	REFERENCE_LIST,
	/** read-only, computed from other tables, registered by hand; holds no value of its own */
	COMPUTED,
	/**
	 * search-only (step 13, decision D2: {@code actor}), registered by hand: only a search condition; no value of the
	 * entry, no field state, no task, not in forms, export or sorting
	 */
	SEARCH
}
