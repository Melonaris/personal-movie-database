package com.pmdb.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One whole submitted round of the export (step 23.6, file version 7): its id, when it was submitted, and its 5 entries
 * with their places (place 1 best, ties share a place), by place. Only rounds whose 5 entries the export carries.
 */
public record ExportedRound(UUID id, Instant submittedAt, List<RoundPlace> places) {

	public ExportedRound {
		places = List.copyOf(places);
	}

}
