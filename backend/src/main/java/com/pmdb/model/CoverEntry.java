package com.pmdb.model;

/**
 * One tile of a collection's cover (step 28.17, plan.md → Feature 20, "Counts and cover"): an entry within the
 * collection that the session sees, with its poster, or null without one (the tile then shows the entry's own
 * placeholder).
 *
 * @param title the entry's title
 * @param posterPath its TMDB poster path, or null
 */
public record CoverEntry(String title, String posterPath) {
}
