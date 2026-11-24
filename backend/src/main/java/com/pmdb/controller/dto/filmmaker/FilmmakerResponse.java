package com.pmdb.controller.dto.filmmaker;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/** A director / creator suggestion (step 20). Filmmakers have no hidden flag, so both modes get this one shape. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FilmmakerResponse(UUID id, String name, Integer tmdbPersonId) {
}
