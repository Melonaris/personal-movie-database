package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A tag or genre in the full-mode export, with its own hidden flag. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FullExportLabel(String name, Integer tmdbGenreId, boolean hidden) {
}
