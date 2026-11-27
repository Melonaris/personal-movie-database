package com.pmdb.controller.dto.collection;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.UUID;

/**
 * {@code POST /api/collections/{id}/entries} body (step 28): {@code {entryIds}}, 1 to 200 live entries the session
 * sees; the service checks the size and every id ({@code entryIds[n]} "is not an entry").
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CollectionEntriesRequest(List<UUID> entryIds) {
}
