package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/**
 * A director or creator in the export file (step 20, file version 5). {@code id} is only a reference inside the file:
 * a movie's {@code directors} and a series' {@code creators} name it. One shape for both modes (filmmakers have no
 * hidden flag).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExportFilmmaker(UUID id, String name, Integer tmdbPersonId) {
}
