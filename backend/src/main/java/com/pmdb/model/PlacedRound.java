package com.pmdb.model;

import com.pmdb.model.entity.Entry;
import java.time.Instant;
import java.util.Map;

/**
 * A round to store and replay (step 23.6, the import): its entries with their places (place 1 best, competition
 * numbering over the round's size) and when it was submitted, which decides the replay order. 2 to 5 entries (step 32:
 * a file can carry rounds a permanent delete shortened).
 */
public record PlacedRound(Instant submittedAt, Map<Entry, Integer> places) {

	public PlacedRound {
		places = Map.copyOf(places);
	}

}
