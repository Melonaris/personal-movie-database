package com.pmdb.model;

import com.pmdb.model.entity.EntryCollection;
import java.util.List;
import java.util.UUID;

/**
 * A collection as the session sees it (step 28, plan.md → Feature 20, "Counts and cover"), computed per request by
 * {@code CollectionAggregates}.
 *
 * @param collection the collection (one that exists for the session)
 * @param parentIds its parents that exist for the session (for an existing collection: all of them), by name ignoring
 * case, then id
 * @param childCount its direct sub-collections that exist for the session
 * @param entryCount its live direct member entries the session sees
 * @param posterPaths up to 4 posters of the live entries the session sees within it (direct or through
 * sub-collections), by title
 */
public record CollectionInfo(EntryCollection collection, List<UUID> parentIds, int childCount, int entryCount,
		List<String> posterPaths) {

	/** The most posters a collage shows. */
	public static final int MAX_POSTERS = 4;

	public CollectionInfo {
		parentIds = List.copyOf(parentIds);
		posterPaths = List.copyOf(posterPaths);
	}

	/**
	 * At the top level: no parent (plan.md → Feature 20, "Top level"; not stored). The session sees all parents of a
	 * collection that exists for it, so its {@link #parentIds} are all of them.
	 */
	public boolean topLevel() {
		return parentIds.isEmpty();
	}

	/** Sub-collections and entries together (3 sub-collections + 5 entries = 8 members). */
	public int memberCount() {
		return childCount + entryCount;
	}

}
