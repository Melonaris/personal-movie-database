package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * The export file (and the shape the import reads back). {@code version} is the file format: 2 since step 13, with
 * the actors ({@code people}) and every entry's {@code cast}; 3 since step 15, with the composers ({@code composers})
 * and every entry's {@code composer} (a reference to one of them). Version 4 (step 16): an entry's {@code trailer}
 * (the YouTube key). Version 5 (step 20): the directors and creators ({@code filmmakers}) and a movie's
 * {@code directors} / a series' {@code creators} (references to them, in order). 6 since step 21, with the entries' {@code studios} / {@code networks}. 7 since step 23.6, with
 * every entry's {@code id} and the ranking {@code rounds} (each naming its 5 entries by that id); an older file imports
 * unranked. 8 since step 25, with every actor's {@code pictureUnknown} (an older file's actors have no mark). 9 since
 * step 28, with the {@code collections} (left out when there are none; an older file has none). 10 since step 30, with
 * the entries' {@code shorts}. 11 since step 32: a round may have 2 to 5 places (a permanent delete shortens rounds;
 * only a full export carries such rounds, a normal one only rounds of 5); an older file's rounds all have 5. The
 * import reads versions 1 to 11.
 */
public record ExportResponse(int version, Instant exportedAt, List<ExportPersonView> people,
		List<ExportComposer> composers, List<ExportFilmmaker> filmmakers,
		List<ExportEntryView> entries, List<ExportRound> rounds,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<ExportCollectionView> collections) {

	/** The file format version the export writes. */
	public static final int VERSION = 11;

	/** The file format versions the import accepts. */
	public static final Set<Integer> READABLE_VERSIONS = Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11);

}
