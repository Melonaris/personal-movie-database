package com.pmdb.controller.dto.export;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * The body of {@code POST /api/import/preview} and {@code POST /api/import}: an export file ({@code version} 1 or 2,
 * {@code people} (version 2), {@code entries}; {@code exportedAt} and unknown properties are ignored) and, for the
 * import itself, the positions
 * of the entries to leave out ({@code skip}, e.g. the duplicates the preview reported).
 */
public record ImportRequest(Integer version,
		@Size(max = 100000, message = "must have at most 100000 actors") List<@NotNull(message = "must not be null") ImportPerson> people,
		@Size(max = 100000, message = "must have at most 100000 composers") List<@NotNull(message = "must not be null") ImportComposer> composers,
		@Size(max = 100000, message = "must have at most 100000 filmmakers") List<@NotNull(message = "must not be null") ImportFilmmaker> filmmakers,
		@NotNull(message = "is required") @Size(max = 20000, message = "must have at most 20000 entries") List<@NotNull(message = "must not be null") @Valid ImportEntry> entries,
		List<@NotNull(message = "must only contain positions") Integer> skip) {
}
