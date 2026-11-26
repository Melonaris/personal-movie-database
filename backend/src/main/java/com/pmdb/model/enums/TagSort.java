package com.pmdb.model.enums;

/** Sort orders of the Tags page (see docs/drafts/tags-page.md). */
public enum TagSort {
	/** the name as written, A-Z ignoring case, then id */
	NAME,
	/** the entry count, most first, then name ignoring case, then id */
	ENTRIES
}
