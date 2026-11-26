package com.pmdb.controller.dto.ranking;

import java.util.List;
import java.util.UUID;

/**
 * A ranked round ({@code POST /api/ranking/rounds}, step 23.4): the token of {@code GET /api/ranking/round} and a place
 * for each of its 5 entries (1 best; tied entries share a place, the next one skips: 1, 2, 2, 4, 5). No Bean
 * Validation: every check is the ranking service's, so every refused round gets the same answer.
 */
public record RoundSubmitRequest(String token, List<Place> places) {

	/** {@code entry} is the entry's id. */
	public record Place(UUID entry, Integer place) {
	}

}
