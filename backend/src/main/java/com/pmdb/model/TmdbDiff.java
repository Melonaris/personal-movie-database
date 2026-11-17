package com.pmdb.model;

import java.util.List;
import java.util.UUID;

/**
 * The comparison screen of one entry: the fields where TMDB has a value that differs from the entry's current value
 * ({@code differing}, field keys plus {@code seasons}, in field order), and both sides of exactly those fields
 * ({@code current} and {@code tmdb}; every other value is null). Season data is compared as a whole.
 */
public record TmdbDiff(UUID entryId, int tmdbId, List<String> differing, TmdbValues current, TmdbValues tmdb) {
}
