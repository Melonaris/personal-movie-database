package com.pmdb.controller.dto.cast;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/** An actor in full mode: {@link PersonResponse} plus its own {@code hidden} flag. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FullPersonResponse(UUID id, String name, String pictureUrl, Integer tmdbPersonId, String tmdbProfilePath,
		@JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean pictureUnknown, boolean hidden) implements PersonView {
}
