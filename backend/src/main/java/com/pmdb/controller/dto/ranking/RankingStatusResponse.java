package com.pmdb.controller.dto.ranking;

/**
 * {@code GET /api/ranking/status} (step 23.4), counted over the session's eligible entries only (spec 15.3):
 * {@code needsRounds} = build-up (login rounds are due), {@code canRank} = 5 or more eligible entries,
 * {@code unranked} = eligible entries with no round yet.
 */
public record RankingStatusResponse(boolean needsRounds, boolean canRank, long unranked) {
}
