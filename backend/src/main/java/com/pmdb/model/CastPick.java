package com.pmdb.model;

/**
 * One role picked from the TMDB cast to attach to an entry ({@code EntryRequest.addCast}, step 13): which TMDB role
 * ({@code tmdbRoleKey}, see {@code TmdbMapper}), and the user's character text (null or blank = no character) and
 * voice flag. Everything else (the actor, the billing order, the episode count) comes from TMDB.
 */
public record CastPick(String tmdbRoleKey, String character, boolean voice) {
}
