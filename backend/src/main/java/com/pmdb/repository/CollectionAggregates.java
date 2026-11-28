package com.pmdb.repository;

import com.pmdb.model.CollectionInfo;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.EntryCollection;
import java.util.List;

/**
 * The collections' counts and collage (step 28, plan.md → Feature 20, "Counts and cover"; a Spring Data fragment of
 * {@link CollectionRepository}, implemented with the Criteria API in {@link CollectionAggregatesImpl}, the
 * {@code GenreAggregatesImpl} pattern). Filtered like every collection read: {@code VisibilitySpecs.ownerVisibleTo} on
 * the member entries and the existence rule ({@code VisibilitySpecs.collectionExists}) on the parents and children.
 */
public interface CollectionAggregates {

	/**
	 * Each of {@code collections} (got through a {@code ctx} method, so they exist for the session) as the session sees
	 * it, in the given order: its existing parents, the counts of its existing direct sub-collections and live direct
	 * entries the session sees, its cover: the first {@link CollectionInfo#MAX_POSTERS} live entries the session sees (step 28.17)
	 * within it (the first by title). A few grouped queries for the whole list.
	 */
	List<CollectionInfo> summarize(SessionContext ctx, List<EntryCollection> collections);

}
