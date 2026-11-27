package com.pmdb.controller.dto.collection;

import java.util.List;
import java.util.UUID;

/**
 * {@code GET /api/collections/{id}} (step 28): the collection, its parents that exist for the session (by name), its
 * sub-collections that exist for it (by name ignoring case, then id) and the ids of its live direct entries the session
 * sees (for the "Already in" marks). The collection page's entry list is its own endpoint.
 */
public record CollectionDetailResponse(CollectionView collection, List<CollectionParentResponse> parents,
		List<CollectionView> children, List<UUID> entryIds) {

	/** A parent of the collection: its id and name. */
	public record CollectionParentResponse(UUID id, String name) {
	}

}
