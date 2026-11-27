package com.pmdb.model;

import java.util.List;

/**
 * What an import would do, without changing anything: the counts of the file and the entries that look like ones
 * already in the database. Duplicates only name entries the session may see.
 *
 * @param entries how many entries the file has
 * @param movies how many of them are movies
 * @param series how many of them are series
 * @param watchEvents how many viewings the file has
 * @param watchthroughs how many watchthroughs the file has
 * @param collections how many collections the import creates (step 28: a collection that ends up without a member is
 * left out and not counted)
 * @param duplicates the file's entries (by position) with the existing entries they resemble
 */
public record ImportPreview(int entries, int movies, int series, int watchEvents, int watchthroughs, int collections,
		List<Duplicate> duplicates) {

	public ImportPreview {
		duplicates = List.copyOf(duplicates);
	}

	/** An entry of the file and the existing entries it resembles (same TMDB id or similar title). */
	public record Duplicate(int index, String title, List<SimilarEntry> matches) {

		public Duplicate {
			matches = List.copyOf(matches);
		}

	}

}
