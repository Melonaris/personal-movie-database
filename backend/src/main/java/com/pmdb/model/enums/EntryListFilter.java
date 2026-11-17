package com.pmdb.model.enums;

/**
 * The quick filters of the entry list. "Currently watching" comes with watch tracking (step 5); anything more complex
 * is the search (step 6).
 */
public enum EntryListFilter {
	ALL,
	/** status WANT_TO_WATCH */
	WATCHLIST,
	/** status WATCHED */
	WATCHED,
	/** status null without an unknown marker: the entry has a "status needs input" task */
	STATUS_NEEDS_INPUT
}
