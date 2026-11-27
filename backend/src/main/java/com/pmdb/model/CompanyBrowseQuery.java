package com.pmdb.model;

import com.pmdb.model.enums.CompanySort;

/**
 * The Studios and Networks page's query (plan.md → Feature 17), for studios and for networks alike.
 *
 * @param q the name contains this text, ignoring case (trimmed; null or blank = no filter)
 * @param sort sort order (null = {@link CompanySort#NAME})
 */
public record CompanyBrowseQuery(String q, CompanySort sort) {

	public CompanyBrowseQuery {
		q = q == null || q.isBlank() ? null : q.strip();
		sort = sort == null ? CompanySort.NAME : sort;
	}

}
