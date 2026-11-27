package com.pmdb.repository;

import com.pmdb.model.CollectionInfo;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.EntryCollection;
import java.util.List;

/**
 * The collections' counts and collage (step 28, plan.md → Feature 20, "Counts and cover"; a Spring Data fragment of
 * {@link CollectionRepository}, implemented with the Criteria API in {@link CollectionAggregatesImpl}, the
 * {@code GenreAggregatesImpl} pattern). Filtered like every collection read: {@code VisibilitySpecs.ownerVisibleTo} on
 * the member entries, the existence rule ({@code VisibilitySpecs.collectionExists}) on the parents and children, and in
 * normal mode only reach rows with {@code visible_path} for the collage.
 */
public interface CollectionAggregates {

	/**
	 * Each of {@code collections} (got through a {@code ctx} method, so they exist for the session) as the session sees
	 * it, in the given order: its existing parents, the counts of its existing direct sub-collections and live direct
	 * entries the session sees, up to {@link CollectionInfo#MAX_POSTERS} posters of the live entries the session sees
	 * within it (the first by title), and in full mode its two marks. A few grouped queries for the whole list.
	 */
	List<CollectionInfo> summarize(SessionContext ctx, List<EntryCollection> collections);

}
