package com.pmdb.model;

import java.util.UUID;

/**
 * A role added by hand (decision D4, step 13): an existing actor the session can see ({@code personId}) or a new actor
 * by name ({@code personName}, always created new), exactly one of the two; the character (null or blank = none) and
 * the voice flag.
 */
public record NewRole(UUID personId, String personName, String character, boolean voice) {
}
