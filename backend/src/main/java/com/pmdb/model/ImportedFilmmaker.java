package com.pmdb.model;

/**
 * A director or creator of an import file (step 20, file version 5): {@code id} is the reference an entry's
 * {@code directors} / {@code creators} use inside the file.
 */
public record ImportedFilmmaker(String id, String name, Integer tmdbPersonId) {
}
