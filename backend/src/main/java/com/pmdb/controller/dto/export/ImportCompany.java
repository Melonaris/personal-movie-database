package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A studio or network of an import file (step 21, file version 6); {@code hidden} is the raw value (see
 * {@link ImportEntry}).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportCompany(String name, Integer tmdbId, Object hidden) {
}
