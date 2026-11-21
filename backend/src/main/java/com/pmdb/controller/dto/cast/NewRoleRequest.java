package com.pmdb.controller.dto.cast;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * {@code POST /api/entries/{id}/cast} body (decision D4, step 13): {@code person} is an existing actor the session can
 * see ({@code {"id": ...}}) or a new one ({@code {"name": ...}}), exactly one of the two; the character (trimmed, blank
 * = none) and the voice flag (absent = false). The service checks the rest.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record NewRoleRequest(@NotNull(message = "is required") PersonRef person,
		@Size(max = 200, message = "must be at most 200 characters") String character, Boolean voice) {

	/** An existing actor by id, or a new one by name (1 to 300 characters, checked by the service: 400 person.name). */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record PersonRef(UUID id, String name) {
	}

}
