package com.pmdb.entry;

/**
 * The quick filters and sort orders of the entry list. "Currently watching" comes with watch tracking (step 5);
 * anything more complex is the search (step 6).
 *
 * @param filter quick filter
 * @param type only movies or only series, or null for both
 * @param sort sort order
 * @param page zero-based page
 * @param size page size
 * @param hidden full mode only: true = only hidden entries, false = only visible ones, null = both. Ignored in normal
 * mode, exactly like any unknown parameter.
 */
public record EntryListQuery(Filter filter, EntryType type, Sort sort, int page, int size, Boolean hidden) {

	public static final int MAX_SIZE = 200;

	public enum Filter {
		ALL,
		/** status WANT_TO_WATCH */
		WATCHLIST,
		/** status WATCHED */
		WATCHED,
		/** status null without an unknown marker: the entry has a "status needs input" task */
		STATUS_NEEDS_INPUT
	}

	public enum Sort {
		/** title A-Z (case-insensitive) */
		TITLE,
		/** newest first */
		CREATED,
		/** recently changed first */
		UPDATED,
		/** newest release first, entries without a date last */
		RELEASE_DATE
	}

	public EntryListQuery {
		filter = filter == null ? Filter.ALL : filter;
		sort = sort == null ? Sort.TITLE : sort;
		page = Math.max(0, page);
		size = Math.clamp(size, 1, MAX_SIZE);
	}

	public EntryListQuery(Filter filter, EntryType type, Sort sort, int page, int size) {
		this(filter, type, sort, page, size, null);
	}

}
