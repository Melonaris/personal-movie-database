package com.pmdb.controller.dto.export;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * The export file (and the shape the import reads back). {@code version} is the file format: 2 since step 13, with
 * the actors ({@code people}) and every entry's {@code cast}; the import still reads version 1 (no actors).
 */
public record ExportResponse(int version, Instant exportedAt, List<ExportPersonView> people,
		List<ExportEntryView> entries) {

	/** The file format version the export writes. */
	public static final int VERSION = 2;

	/** The file format versions the import accepts. */
	public static final Set<Integer> READABLE_VERSIONS = Set.of(1, 2);

}
