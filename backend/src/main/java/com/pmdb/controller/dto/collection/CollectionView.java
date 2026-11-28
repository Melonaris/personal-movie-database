package com.pmdb.controller.dto.collection;

import java.util.List;
import java.util.UUID;

/**
 * Either collection response shape (step 28): {@link CollectionResponse} (normal mode) or
 * {@link FullCollectionResponse} (full mode).
 */
public sealed interface CollectionView permits CollectionResponse, FullCollectionResponse {

	UUID id();

	String name();

	List<UUID> parentIds();

}
