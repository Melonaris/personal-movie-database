package com.pmdb.controller.dto.export;

import com.pmdb.controller.dto.entry.SimilarEntryView;
import java.util.List;

/**
 * What an import would do: the counts of the file and the entries that look like ones that exist already (same TMDB
 * id or similar title), in the session's shape: normal mode only ever sees, and so reports, visible entries.
 * {@code collections} (step 28): how many collections the import would create (those left without a member are not
 * counted).
 */
public record ImportPreviewResponse(int entries, int movies, int series, int watchEvents, int watchthroughs,
		int collections, List<Duplicate> duplicates) {

	/** The entry of the file at {@code index} and the existing entries it resembles. */
	public record Duplicate(int index, String title, List<SimilarEntryView> matches) {
	}

}
