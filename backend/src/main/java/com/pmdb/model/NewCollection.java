package com.pmdb.model;

import java.util.List;
import java.util.UUID;

/**
 * A collection to create (step 28, {@code POST /api/collections}) with its first members. The lists may be null (none)
 * and hold the ids as the client sent them (null items and duplicates included); {@code CollectionService.create}
 * checks them.
 *
 * @param name the name as sent (trimmed and checked by the service)
 * @param description the description as sent, or null
 * @param parentIds the parents to put it in, or null
 * @param entryIds its first member entries, or null
 * @param childIds its first sub-collections, or null
 * @param hidden full mode only; null = not hidden (a normal session's value is never passed on). Chosen here and never
 * changed afterwards
 */
public record NewCollection(String name, String description, List<UUID> parentIds, List<UUID> entryIds,
		List<UUID> childIds, Boolean hidden) {
}
