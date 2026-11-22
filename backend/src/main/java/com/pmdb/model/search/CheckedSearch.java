package com.pmdb.model.search;

import com.pmdb.model.field.FieldMetadata;
import com.pmdb.model.field.FieldType;
import java.util.List;

/**
 * A search that {@code SearchService} has checked.
 *
 * @param filter the checked filter tree, or null for "no restriction"
 * @param sort sort orders over sortable fields (see {@link FieldMetadata#sortable()}) and the sort-only keys (see
 * {@link SortOnlyKey}); the title and the id are appended as tie-breakers when the query is built
 * @param page zero-based page
 * @param size page size
 */
public record CheckedSearch(CheckedFilter filter, List<Sort> sort, int page, int size) {

	public CheckedSearch {
		sort = List.copyOf(sort);
	}

	/**
	 * One checked sort order: a sortable field, or one of the sort-only keys (step 17).
	 *
	 * @param key the field key or sort-only key as sent
	 * @param path the JPA attribute path to order by
	 * @param ignoreCase whether text is compared ignoring case (text and reference fields)
	 */
	public record Sort(String key, String path, boolean ignoreCase, SortDirection dir) {

		/** The order of a sortable field. */
		public static Sort of(FieldMetadata field, SortDirection dir) {
			return new Sort(field.key(), field.path(),
					field.valueType() == FieldType.TEXT || field.valueType() == FieldType.REFERENCE, dir);
		}

		/** The order of a sort-only key. */
		public static Sort of(SortOnlyKey key, SortDirection dir) {
			return new Sort(key.key(), key.path(), false, dir);
		}

	}

}
