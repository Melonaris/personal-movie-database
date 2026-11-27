package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * A collection of an import file (step 28, file version 9), the shape {@link ExportCollection} /
 * {@link FullExportCollection} write. {@code id} is any text, unique among the file's collections; {@code parents}
 * name other collections of the file by it, {@code entries} the file's entries by their {@code id}. The rules are
 * checked by the import service, keyed by position ({@code collections[2].parents[0]}). {@code hidden} is kept as the
 * raw JSON value and only interpreted for a full session. A {@code topLevel} property is ignored like any unknown one
 * (a collection without parents is at the top level).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportCollection(String id, String name, String description, Object hidden, List<String> parents,
		List<String> entries) {
}
