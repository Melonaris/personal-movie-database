package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

/**
 * A collection of the export (step 28, file version 9; plan.md → Feature 20, "Export and import"), normal mode: no
 * {@code hidden} property at all. {@code id} is its id, a reference inside the file; {@code parents} the ids of its
 * parents in the file (none: at the top level; there is no {@code topLevel} property), {@code entries} the ids of its
 * live direct member entries in the file, by title. Empty values are left out.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ExportCollection(UUID id, String name, String description, List<UUID> parents, List<UUID> entries)
		implements ExportCollectionView {
}
