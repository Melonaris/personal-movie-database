package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A studio or network in the export (step 21, file version 6). {@code tmdbId} only for those that have one. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExportCompany(String name, Integer tmdbId) {
}
