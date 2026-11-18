package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A tag or genre in the export. {@code tmdbGenreId} only for genres that have one. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExportLabel(String name, Integer tmdbGenreId) {
}
