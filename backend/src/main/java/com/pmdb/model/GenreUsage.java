package com.pmdb.model;

import com.pmdb.model.entity.Genre;

/**
 * A genre with the number of distinct live entries the session can see that carry it (never zero: an unused genre is
 * not listed).
 */
public record GenreUsage(Genre genre, long entryCount) {
}
