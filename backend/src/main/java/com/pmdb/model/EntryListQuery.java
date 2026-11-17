package com.pmdb.model;

import com.pmdb.model.enums.EntryListFilter;
import com.pmdb.model.enums.EntrySort;
import com.pmdb.model.enums.EntryType;

/**
 * A page of the entry list with a quick filter.
 *
 * @param filter quick filter
 * @param type only movies or only series, or null for both
 * @param sort sort order
 * @param page zero-based page
 * @param size page size
 * @param hidden full mode only: true = only hidden entries, false = only visible ones, null = both. Ignored in normal
 * mode, exactly like any unknown parameter.
 */
public record EntryListQuery(EntryListFilter filter, EntryType type, EntrySort sort, int page, int size,
		Boolean hidden) {

	public static final int MAX_SIZE = 200;

	public EntryListQuery {
		filter = filter == null ? EntryListFilter.ALL : filter;
		sort = sort == null ? EntrySort.TITLE : sort;
		page = Math.max(0, page);
		size = Math.clamp(size, 1, MAX_SIZE);
	}

	public EntryListQuery(EntryListFilter filter, EntryType type, EntrySort sort, int page, int size) {
		this(filter, type, sort, page, size, null);
	}

}
