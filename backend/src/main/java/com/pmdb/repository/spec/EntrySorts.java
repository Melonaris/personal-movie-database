package com.pmdb.repository.spec;

import com.pmdb.model.enums.EntrySort;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;

/** The sort orders of entries; the id last makes each one stable (review R40). */
public final class EntrySorts {

	private static final Order ID = Order.asc("id");

	private static final Order TITLE = Order.asc("title").ignoreCase();

	/** Title ignoring case, then id: the entry list's TITLE sort, the tasks and the duplicate check. */
	public static final Sort BY_TITLE = Sort.by(TITLE, ID);

	/**
	 * Oldest first; entries with the same creation time by title ignoring case, then by id, so every export of the same
	 * data has the same order (review R48; the import gives file entries without a creation time increasing ones).
	 */
	public static final Sort OLDEST_FIRST = Sort.by(Order.asc("createdAt"), TITLE, ID);

	private EntrySorts() {
	}

	/** The sort of the entry list. */
	public static Sort of(EntrySort sort) {
		return switch (sort) {
			case TITLE -> BY_TITLE;
			case CREATED -> Sort.by(Order.desc("createdAt"), ID);
			case UPDATED -> Sort.by(Order.desc("updatedAt"), ID);
			case RELEASE_DATE -> Sort.by(Order.desc("releaseDate").nullsLast(), TITLE, ID);
		};
	}

}
