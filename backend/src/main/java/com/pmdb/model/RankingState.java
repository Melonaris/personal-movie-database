package com.pmdb.model;

import java.util.UUID;

/**
 * One entry's ranking values as the ranking math sees them (step 23, plan.md → Feature 14, ranking-spec.md sections 5,
 * 6 and 8): the Glicko-1 rating, its deviation (RD) and the number of submitted rounds the entry was part of. Never
 * sent to the client; responses only carry the {@link EntryScore} computed from these values.
 */
public record RankingState(UUID id, double rating, double rd, int rounds) {

	/** Ranked = part of at least one round; an unranked entry has no score and is left out of every other score. */
	public boolean ranked() {
		return rounds > 0;
	}

}
