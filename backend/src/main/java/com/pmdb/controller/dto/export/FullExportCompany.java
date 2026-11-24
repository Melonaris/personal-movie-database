package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A studio or network in the full-mode export (step 21), with its own hidden flag. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FullExportCompany(String name, Integer tmdbId, boolean hidden) {
}
