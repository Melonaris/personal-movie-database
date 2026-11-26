package com.pmdb.model.enums;

/** Sort orders of the Genres page (plan.md → Feature 14, see docs/drafts/genres-page.md). */
public enum GenreSort {
	/** the name as written, A-Z ignoring case, then id */
	NAME,
	/** the entry count, most first, then name ignoring case, then id */
	ENTRIES
}
