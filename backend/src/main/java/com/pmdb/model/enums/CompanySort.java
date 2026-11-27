package com.pmdb.model.enums;

/** Sort orders of the Studios and Networks page (plan.md → Feature 17), the same two as the Genres page's. */
public enum CompanySort {
	/** the name as written, A-Z ignoring case, then id */
	NAME,
	/** the entry count, most first, then name ignoring case, then id */
	ENTRIES
}
