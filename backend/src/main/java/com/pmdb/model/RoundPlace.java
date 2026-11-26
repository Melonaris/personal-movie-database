package com.pmdb.model;

import java.util.UUID;

/**
 * One entry's place in a submitted round (step 23.4): place 1 is best, tied entries share a place (1, 2, 2, 4, 5).
 * Either value may be missing in what the client sent; the ranking service refuses such a round.
 */
public record RoundPlace(UUID entryId, Integer place) {
}
