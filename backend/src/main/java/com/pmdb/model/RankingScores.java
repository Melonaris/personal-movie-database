package com.pmdb.model;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The scores of one session's eligible entries (plan.md → Feature 14 "Display"). An entry is in at most one of the two:
 * ranked eligible entries have a score; eligible entries with 0 rounds are unranked ("Unranked"); an entry in neither
 * (no watch history, trashed, or not visible to the session) shows nothing.
 *
 * @param ranked the score per ranked eligible entry id
 * @param unranked the ids of the eligible entries with 0 rounds
 */
public record RankingScores(Map<UUID, EntryScore> ranked, Set<UUID> unranked) {

	public RankingScores {
		ranked = Map.copyOf(ranked);
		unranked = Set.copyOf(unranked);
	}

	/** The entry's score; null when it is unranked or not eligible. */
	public EntryScore scoreOf(UUID entryId) {
		return ranked.get(entryId);
	}

	/** Eligible with 0 rounds. */
	public boolean isUnranked(UUID entryId) {
		return unranked.contains(entryId);
	}

}
