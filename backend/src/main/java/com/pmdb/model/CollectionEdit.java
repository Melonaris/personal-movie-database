package com.pmdb.model;

import java.util.List;
import java.util.UUID;

/**
 * An edit of a collection's own fields and parents (step 28, {@code PATCH /api/collections/{id}}): only what the
 * request carried changes.
 *
 * @param nameSet whether {@code name} was in the request
 * @param name the name as sent
 * @param descriptionSet whether {@code description} was in the request (null clears it)
 * @param description the description as sent
 * @param parentIds the parents after the edit (the session sees all of a collection's parents), or null to leave them
 */
public record CollectionEdit(boolean nameSet, String name, boolean descriptionSet, String description,
		List<UUID> parentIds) {
}
