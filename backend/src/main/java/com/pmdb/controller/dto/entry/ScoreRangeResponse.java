package com.pmdb.controller.dto.entry;

/**
 * The likely range of an entry's ranking score (step 23.5, ranking-spec.md 8.1): the score at {@code rating − RD} and at
 * {@code rating + RD} against the same entries as the score. Not rounded; the display shows one decimal.
 */
public record ScoreRangeResponse(double low, double high) {
}
