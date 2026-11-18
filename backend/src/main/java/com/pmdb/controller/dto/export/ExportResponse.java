package com.pmdb.controller.dto.export;

import java.time.Instant;
import java.util.List;

/** The export file (and the shape the import reads back). {@code version} is the file format. */
public record ExportResponse(int version, Instant exportedAt, List<ExportEntryView> entries) {

	/** The file format version the export writes and the import accepts. */
	public static final int VERSION = 1;

}
