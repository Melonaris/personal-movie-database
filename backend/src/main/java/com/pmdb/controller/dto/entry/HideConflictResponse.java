package com.pmdb.controller.dto.entry;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The 409 body of a full-mode hide of an entry that is in collections that are not hidden (step 28, plan.md → Feature
 * 20, "Hiding an entry that is in collections"): {@code {"errors": {"hidden": "..."}, "collections": [{id, name}…]}}.
 * Sending the change again with {@code ?forceHidden=true} takes the entry out of those collections and hides it.
 */
public record HideConflictResponse(Map<String, String> errors, List<HeldIn> collections) {

	/** A collection that is not hidden and holds the entry. */
	public record HeldIn(UUID id, String name) {
	}

}
