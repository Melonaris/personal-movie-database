package com.pmdb.controller.dto.collection;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

/**
 * A collection in full mode: {@link CollectionResponse} plus its own {@code hidden} flag and the full build's two marks.
 *
 * @param hasHiddenContent it holds a live hidden entry or a hidden sub-collection ("Has hidden content")
 * @param onlyInFullMode it is not hidden but doesn't exist in normal mode ("Not visible in normal mode": only under
 * hidden collections, or only hidden members)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FullCollectionResponse(UUID id, String name, String description, List<UUID> parentIds, boolean topLevel,
		int memberCount, int childCount, int entryCount, List<String> posterPaths, boolean hidden,
		boolean hasHiddenContent, boolean onlyInFullMode) implements CollectionView {
}
