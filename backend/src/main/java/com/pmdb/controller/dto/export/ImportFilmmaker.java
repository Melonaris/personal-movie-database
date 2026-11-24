package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A director or creator of an import file (step 20, file version 5): {@code id} is the reference an entry's
 * {@code directors} / {@code creators} use inside the file. Linked by {@code tmdbPersonId}, else by name ignoring
 * case, else created.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportFilmmaker(String id, String name, Integer tmdbPersonId) {
}
