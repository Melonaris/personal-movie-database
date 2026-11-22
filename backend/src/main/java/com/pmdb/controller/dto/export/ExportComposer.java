package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/**
 * A composer in the export file (step 15, file version 3). {@code id} is only a reference inside the file: an entry's
 * {@code composer} names it. One shape for both modes (composers have no hidden flag).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExportComposer(UUID id, String name, Integer tmdbPersonId) {
}
