package com.pmdb.model;

import com.pmdb.model.enums.GenreSort;

/**
 * The Genres page's query (see docs/drafts/genres-page.md).
 *
 * @param q the name contains this text, ignoring case (trimmed; null or blank = no filter)
 * @param sort sort order (null = {@link GenreSort#NAME})
 */
public record GenreBrowseQuery(String q, GenreSort sort) {

	public GenreBrowseQuery {
		q = q == null || q.isBlank() ? null : q.strip();
		sort = sort == null ? GenreSort.NAME : sort;
	}

}
