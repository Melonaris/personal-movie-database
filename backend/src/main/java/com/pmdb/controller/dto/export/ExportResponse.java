package com.pmdb.controller.dto.export;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * The export file (and the shape the import reads back). {@code version} is the file format: 2 since step 13, with
 * the actors ({@code people}) and every entry's {@code cast}; 3 since step 15, with the composers ({@code composers})
 * and every entry's {@code composer} (a reference to one of them). Version 4 (step 16): an entry's {@code trailer}
 * (the YouTube key). Version 5 (step 20): the directors and creators ({@code filmmakers}) and a movie's
 * {@code directors} / a series' {@code creators} (references to them, in order). 6 since step 21, with the entries' {@code studios} / {@code networks}. The import
 * reads versions 1 to 6.
 */
public record ExportResponse(int version, Instant exportedAt, List<ExportPersonView> people,
		List<ExportComposer> composers, List<ExportFilmmaker> filmmakers,
		List<ExportEntryView> entries) {

	/** The file format version the export writes. */
	public static final int VERSION = 6;

	/** The file format versions the import accepts. */
	public static final Set<Integer> READABLE_VERSIONS = Set.of(1, 2, 3, 4, 5, 6);

}
