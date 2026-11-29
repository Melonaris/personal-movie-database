package com.pmdb.controller.dto.export;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * The body of {@code POST /api/import/preview} and {@code POST /api/import}: an export file ({@code version} 1 or 2,
 * {@code people} (version 2), {@code entries}; {@code exportedAt} and unknown properties are ignored) and, for the
 * import itself, the positions
 * of the entries to leave out ({@code skip}, e.g. the duplicates the preview reported). Since step 23.6 (file version 7)
 * the ranking {@code rounds}, naming the file's entries by their {@code id}. Since step 28 (file version 9) the
 * {@code collections}, naming each other and the file's entries by their {@code id}. Since step 32 (file version 11)
 * a round may have 2 to 5 places.
 */
public record ImportRequest(Integer version,
		@Size(max = 100000, message = "must have at most 100000 actors") List<@NotNull(message = "must not be null") ImportPerson> people,
		@Size(max = 100000, message = "must have at most 100000 composers") List<@NotNull(message = "must not be null") ImportComposer> composers,
		@Size(max = 100000, message = "must have at most 100000 filmmakers") List<@NotNull(message = "must not be null") ImportFilmmaker> filmmakers,
		@NotNull(message = "is required") @Size(max = 20000, message = "must have at most 20000 entries") List<@NotNull(message = "must not be null") @Valid ImportEntry> entries,
		List<@NotNull(message = "must only contain positions") Integer> skip,
		@Size(max = 1000000, message = "must have at most 1000000 rounds") List<@NotNull(message = "must not be null") @Valid ImportRound> rounds,
		@Size(max = 100000, message = "must have at most 100000 collections") List<@NotNull(message = "must not be null") ImportCollection> collections) {
}
