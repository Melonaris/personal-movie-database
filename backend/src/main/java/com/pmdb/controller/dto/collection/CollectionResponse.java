package com.pmdb.controller.dto.collection;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

/**
 * A collection in normal mode (step 28, plan.md → Feature 20, "Endpoints"); everything as the session sees it. Has no
 * {@code hidden} property at all.
 *
 * @param description absent when there is none
 * @param parentIds the parents that exist for the session, by name
 * @param topLevel it has no parent (not stored)
 * @param memberCount {@code childCount + entryCount}
 * @param childCount the direct sub-collections that exist for the session
 * @param entryCount the live direct entries the session sees
 * @param posterPaths the collage: up to 4 posters of the live entries the session sees within it, by title
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CollectionResponse(UUID id, String name, String description, List<UUID> parentIds, boolean topLevel,
		int memberCount, int childCount, int entryCount, List<String> posterPaths) implements CollectionView {
}
