package com.pmdb.model;

/**
 * Where the ranking stands for one session, counted over its eligible entries only (plan.md → Feature 14 "Endpoints
 * and hidden mode"; ranking-spec.md sections 14 and 15.3).
 *
 * @param needsRounds build-up: at least 5 eligible entries and one of them below 6 rounds (login rounds are due)
 * @param canRank at least 5 eligible entries, so a round can be picked
 * @param unranked how many eligible entries have 0 rounds
 */
public record RankingStatus(boolean needsRounds, boolean canRank, long unranked) {
}
