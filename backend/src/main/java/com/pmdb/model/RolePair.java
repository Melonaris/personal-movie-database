package com.pmdb.model;

import java.util.UUID;

/**
 * A role reduced to what makes it the same role (review R60): its actor and its character (as stored; null = none).
 * Read by {@code CastRoleRepository.rolePairsOf} for the duplicate skip of {@code addCast} only; never returned.
 */
public record RolePair(UUID personId, String character) {
}
