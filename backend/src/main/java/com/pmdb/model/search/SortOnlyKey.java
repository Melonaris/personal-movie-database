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
	CREATED_AT("createdAt", "createdAt"),

	/** When the entry last changed. */
	UPDATED_AT("updatedAt", "updatedAt"),

	/** The start day of the entry's IN_PROGRESS watchthrough (a read-only formula on the entry); none = no value. */
	WATCH_STARTED("watchStarted", "watchStarted"),

	/**
	 * The entry ranking's score (step 23.5, plan.md → Feature 14): sortable, never filterable (it depends on every other
	 * entry the session sees). Sorts by the rating of a ranked eligible entry (a read-only formula on the entry), which
	 * is the score's order; unranked entries and entries without watch history have no value, so they come last.
	 */
	SCORE("score", "scoreOrder");

	private final String key;

	private final String path;

	SortOnlyKey(String key, String path) {
		this.key = key;
		this.path = path;
	}

	/** The key as sent in a sort order. */
	public String key() {
		return key;
	}

	/** The attribute of {@code Entry} the order uses. */
	public String path() {
		return path;
	}

	public static Optional<SortOnlyKey> find(String key) {
		return Arrays.stream(values()).filter(k -> k.key.equals(key)).findFirst();
	}

}
