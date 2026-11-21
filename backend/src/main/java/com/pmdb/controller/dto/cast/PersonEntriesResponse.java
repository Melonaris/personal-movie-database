package com.pmdb.controller.dto.cast;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.controller.dto.entry.EntryView;
import java.util.List;
import java.util.UUID;

/**
 * {@code GET /api/people/{id}/entries} (decision D1, step 13): the actor in the session's shape and every live entry
 * the session can see with a role of it (each in the session's shape), with the actor's roles there.
 */
public record PersonEntriesResponse(PersonView person, List<Item> entries) {

	/** One entry with the actor's roles on it. */
	public record Item(EntryView entry, List<Role> roles) {
	}

	/** One role of the actor (the actor itself is the page's). */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Role(UUID id, String character, boolean voice, Integer order, Integer episodeCount) {
	}

}
