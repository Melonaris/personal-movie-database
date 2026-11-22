package com.pmdb.model.search;

import java.util.Arrays;
import java.util.Optional;

/**
 * Keys the search can sort by that are not fields (step 17, plan.md → Feature 8): they are not in {@code /api/fields}
 * and a condition on them is the usual "is not a known field" 400. They exist in both modes; the entries they sort
 * are already filtered for the session, and none of them says anything about hiding.
 */
public enum SortOnlyKey {

	/** When the entry was added. */
	CREATED_AT("createdAt"),

	/** When the entry last changed. */
	UPDATED_AT("updatedAt"),

	/** The start day of the entry's IN_PROGRESS watchthrough (a read-only formula on the entry); none = no value. */
	WATCH_STARTED("watchStarted");

	private final String key;

	SortOnlyKey(String key) {
		this.key = key;
	}

	/** The key as sent in a sort order; also the attribute of {@code Entry} the order uses. */
	public String key() {
		return key;
	}

	public String path() {
		return key;
	}

	public static Optional<SortOnlyKey> find(String key) {
		return Arrays.stream(values()).filter(k -> k.key.equals(key)).findFirst();
	}

}
