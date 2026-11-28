package com.pmdb.controller.dto.collection;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

/**
 * A collection in full mode: {@link CollectionResponse} plus its own {@code hidden} flag (chosen at creation, never
 * changed).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FullCollectionResponse(UUID id, String name, String description, List<UUID> parentIds, boolean topLevel,
		int memberCount, int childCount, int entryCount, List<CoverEntryResponse> cover, boolean hidden) implements CollectionView {
}
