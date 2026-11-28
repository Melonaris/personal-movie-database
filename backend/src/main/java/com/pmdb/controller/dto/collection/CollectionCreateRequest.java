package com.pmdb.controller.dto.collection;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.UUID;

/**
 * {@code POST /api/collections} body (step 28): {@code {name, description?, parentIds?, entryIds?, childIds?, hidden?}}.
 * At least one entry or sub-collection; the service checks the name (1 to 100 characters after trimming), the
 * description (at most 2000), the list sizes ({@code parentIds} at most 50, {@code entryIds} and {@code childIds} at
 * most 200 each) and every id.
 * <p>
 * {@code hidden} is kept as the raw JSON value and only interpreted for a full session (see the collection mapper),
 * like every request's {@code hidden}: normal mode ignores any value exactly like an unknown property.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CollectionCreateRequest(String name, String description, List<UUID> parentIds, List<UUID> entryIds,
		List<UUID> childIds, Object hidden) {
}
