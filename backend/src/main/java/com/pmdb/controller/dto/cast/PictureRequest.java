package com.pmdb.controller.dto.cast;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.pmdb.service.PictureUrls;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * {@code PUT /api/people/{id}/picture} body (step 13): the picture's URL. Bean Validation repeats the length and the
 * shape (surrounding whitespace allowed: the service trims it); the service checks the whole rule
 * ({@code PictureUrls}: also no user info, a host), the database's CHECK is the backstop. Every violation is the same
 * 400 {@code pictureUrl} message.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PictureRequest(@NotNull(message = PictureUrls.MESSAGE) @Size(max = PictureUrls.MAX_LENGTH,
		message = PictureUrls.MESSAGE) @Pattern(regexp = "(?i)\\s*https?://\\S+\\s*",
				message = PictureUrls.MESSAGE) String pictureUrl) {

}
