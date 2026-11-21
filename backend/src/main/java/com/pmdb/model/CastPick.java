package com.pmdb.model;

/**
 * One role picked from the TMDB cast to attach to an entry ({@code EntryRequest.addCast}, step 13, review R60): which
 * TMDB role (its actor's {@code tmdbPersonId} and TMDB's {@code tmdbCharacter} as the preview or the comparison screen
 * showed it; null = TMDB's role without a character), and the user's character text (null or blank = no character)
 * and voice flag. Everything else (the actor's name, the billing order, the episode count) comes from TMDB.
 */
public record CastPick(Integer tmdbPersonId, String tmdbCharacter, String character, boolean voice) {
}
