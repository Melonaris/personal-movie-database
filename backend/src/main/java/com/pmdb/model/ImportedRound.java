package com.pmdb.model;

import java.time.Instant;
import java.util.List;

/**
 * One round of an import file (step 23.6, file version 7), as the import service takes it. {@code id} is only a
 * reference inside the file (the import stores every round under a new id); each place's {@code entry} is the
 * {@code id} of an entry of the file. Anything may be missing or null here; the import service checks it.
 */
public record ImportedRound(String id, Instant submittedAt, List<Place> places) {

	public ImportedRound {
		places = places == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(places));
	}

	/** One entry's place: {@code entry} names an entry of the file by its id there; place 1 is best. */
	public record Place(String entry, Integer place) {
	}

}
