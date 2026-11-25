package com.pmdb.model.enums;

/** Sort orders of the Actors page (step 22, plan.md → Feature 13). */
public enum PersonSort {
	/** the name as written, A-Z ignoring case (so by first name), then id */
	NAME,
	/** the entry count, most first, then name ignoring case, then id */
	ENTRIES
}
