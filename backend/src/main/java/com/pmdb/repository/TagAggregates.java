package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import com.pmdb.model.TagBrowseQuery;
import com.pmdb.model.TagUsage;
import java.util.List;

/**
 * The Tags page's aggregates (a Spring Data fragment of {@link TagRepository}, implemented with the Criteria API in
 * {@link TagAggregatesImpl}): counting needs a join and a group, which a Specification can't do. Filtered like the
 * label queries: {@code VisibilitySpecs.ownerVisibleTo} on the entry, {@code linkedLabelVisibleTo} on the tag.
 */
public interface TagAggregates {

	/**
	 * Every tag with at least one live entry the session can see, each with its count of those entries, in the
	 * query's order. Normal mode: a tag not hidden and only visible entries are counted (hidden entries and trashed
	 * ones never count); full mode: every tag a live entry carries, hidden entries included.
	 */
	List<TagUsage> browse(SessionContext ctx, TagBrowseQuery query);

}
