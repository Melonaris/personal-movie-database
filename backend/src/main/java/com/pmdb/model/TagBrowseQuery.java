package com.pmdb.model;

import com.pmdb.model.enums.TagSort;

/**
 * The Tags page's query (see docs/drafts/tags-page.md).
 *
 * @param q the name contains this text, ignoring case (trimmed; null or blank = no filter)
 * @param sort sort order (null = {@link TagSort#NAME})
 */
public record TagBrowseQuery(String q, TagSort sort) {

	public TagBrowseQuery {
		q = q == null || q.isBlank() ? null : q.strip();
		sort = sort == null ? TagSort.NAME : sort;
	}

}
