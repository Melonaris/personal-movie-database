package com.pmdb.model;

import com.pmdb.model.entity.Entry;
import java.time.Instant;
import java.util.Map;

/**
 * A round to store and replay (step 23.6, the import): its 5 entries with their places (place 1 best, competition
 * numbering) and when it was submitted, which decides the replay order.
 */
public record PlacedRound(Instant submittedAt, Map<Entry, Integer> places) {

	public PlacedRound {
		places = Map.copyOf(places);
	}

}
