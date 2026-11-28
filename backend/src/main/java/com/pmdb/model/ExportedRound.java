package com.pmdb.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One whole stored round of the export (step 23.6, file version 7): its id, when it was submitted, and its entries with
 * their places (place 1 best, ties share a place, competition numbering), by place. 5 entries, or (step 30, full mode
 * only) 2 to 5 for a round a permanent delete shortened; only rounds whose entries the export all carries.
 */
public record ExportedRound(UUID id, Instant submittedAt, List<RoundPlace> places) {

	public ExportedRound {
		places = List.copyOf(places);
	}

}
