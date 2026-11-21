package com.pmdb.controller.dto.cast;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/**
 * An actor in normal mode (step 13): no {@code hidden} property at all (full mode: {@link FullPersonResponse}).
 * {@code pictureUrl} is the picture the user chose (absent = the stand-in); {@code tmdbProfilePath} is TMDB's profile
 * photo, which the picture input only offers as a preview (decision D3).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PersonResponse(UUID id, String name, String pictureUrl, Integer tmdbPersonId, String tmdbProfilePath)
		implements PersonView {
}
