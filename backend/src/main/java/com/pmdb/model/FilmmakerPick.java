package com.pmdb.model;

/**
 * One director or creator an entry write sets (step 20), resolved and validated before anything is written: a name to
 * link ignoring case or create, with TMDB's person id when it came from the TMDB title's candidates.
 */
public record FilmmakerPick(String name, Integer tmdbPersonId) {
}
