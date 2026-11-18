package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** A tag or genre of an import file; {@code hidden} is the raw value (see {@link ImportEntry}). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportLabel(String name, Integer tmdbGenreId, Object hidden) {
}
