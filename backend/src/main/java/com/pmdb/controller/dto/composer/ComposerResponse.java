package com.pmdb.controller.dto.composer;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/** A composer suggestion (step 15). Composers have no hidden flag, so both modes get this one shape. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ComposerResponse(UUID id, String name, Integer tmdbPersonId) {
}
