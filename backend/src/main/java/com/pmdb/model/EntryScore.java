package com.pmdb.model;

/**
 * What users see of a ranked entry (ranking-spec.md sections 8 and 8.1), computed against the ranked eligible entries
 * the session can see.
 *
 * @param score the share of that list the entry would beat, times 10 (0.0 to 10.0, never exactly either end); not
 * rounded, the display shows one decimal
 * @param certainty {@code round(100 × (1 − RD / 500))}, capped at 99 (percent)
 * @param low the likely range's lower end: the score at {@code rating − RD}
 * @param high the likely range's upper end: the score at {@code rating + RD}
 */
public record EntryScore(double score, int certainty, double low, double high) {
}
