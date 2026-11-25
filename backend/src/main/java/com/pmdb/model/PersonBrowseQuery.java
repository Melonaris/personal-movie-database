package com.pmdb.model;

import com.pmdb.model.enums.PersonSort;

/**
 * A page of the Actors page (step 22, plan.md → Feature 13).
 *
 * @param q the name contains this text, ignoring case (trimmed; null or blank = no filter)
 * @param sort sort order (null = {@link PersonSort#NAME})
 * @param noPicture only actors without a picture URL
 * @param page zero-based page (at least 0)
 * @param size page size (clamped to 1 … {@link EntryListQuery#MAX_SIZE})
 * @param hidden full mode only: true = only actors that are hidden or have a role on a live hidden entry, false = only
 * the others, null = all. Ignored in normal mode, exactly like any unknown parameter.
 */
public record PersonBrowseQuery(String q, PersonSort sort, boolean noPicture, int page, int size, Boolean hidden) {

	public static final int DEFAULT_SIZE = 25;

	public PersonBrowseQuery {
		q = q == null || q.isBlank() ? null : q.strip();
		sort = sort == null ? PersonSort.NAME : sort;
		page = Math.max(0, page);
		size = Math.clamp(size, 1, EntryListQuery.MAX_SIZE);
	}

	/** The same query without the full-mode filter (what a normal session asks, whatever it sent). */
	public PersonBrowseQuery withoutHiddenFilter() {
		return new PersonBrowseQuery(q, sort, noPicture, page, size, null);
	}

}
