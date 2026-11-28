package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

/** A collection in the full-mode export (step 28): {@link ExportCollection} plus its {@code hidden} flag. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record FullExportCollection(UUID id, String name, String description, boolean hidden, List<UUID> parents,
		List<UUID> entries) implements ExportCollectionView {
}
