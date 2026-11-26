package com.pmdb.repository;

import com.pmdb.model.GenreBrowseQuery;
import com.pmdb.model.GenreUsage;
import com.pmdb.model.SessionContext;
import java.util.List;

/**
 * The Genres page's aggregates (a Spring Data fragment of {@link GenreRepository}, implemented with the Criteria API in
 * {@link GenreAggregatesImpl}): counting needs a join and a group, which a Specification can't do. Filtered like the
 * label queries: {@code VisibilitySpecs.ownerVisibleTo} on the entry, {@code linkedLabelVisibleTo} on the genre.
 */
public interface GenreAggregates {

	/**
	 * Every genre with at least one live entry the session can see, each with its count of those entries, in the
	 * query's order. Normal mode: a genre not hidden and only visible entries are counted (hidden entries and trashed
	 * ones never count); full mode: every genre a live entry carries, hidden entries included.
	 */
	List<GenreUsage> browse(SessionContext ctx, GenreBrowseQuery query);

}
