package com.pmdb.model;

import com.pmdb.model.entity.EntryCollection;
import java.util.List;
import java.util.UUID;

/**
 * One collection of the export (step 28, file version 9), already filtered for the session: a collection that exists
 * for it, the ids of its parents (all of them exist for the session too), by name ignoring case, then id, and the ids
 * of its live direct member entries the session sees (all exported), by title ignoring case, then id.
 */
public record ExportedCollection(EntryCollection collection, List<UUID> parentIds, List<UUID> entryIds) {

	public ExportedCollection {
		parentIds = List.copyOf(parentIds);
		entryIds = List.copyOf(entryIds);
	}

}
