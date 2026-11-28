package com.pmdb.model;

import com.pmdb.model.entity.EntryCollection;
import java.util.List;
import java.util.UUID;

/**
 * One collection's page (step 28, {@code GET /api/collections/{id}}), all as the session sees it.
 *
 * @param collection the collection
 * @param parents its parents that exist for the session, by name ignoring case, then id
 * @param children its direct sub-collections that exist for the session, by name ignoring case, then id
 * @param entryIds its live direct member entries the session sees, by title (the "Already in" marks)
 */
public record CollectionDetail(CollectionInfo collection, List<EntryCollection> parents, List<CollectionInfo> children,
		List<UUID> entryIds) {

	public CollectionDetail {
		parents = List.copyOf(parents);
		children = List.copyOf(children);
		entryIds = List.copyOf(entryIds);
	}

}
