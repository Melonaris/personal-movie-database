package com.pmdb.controller.dto.cast;

/**
 * Either shape of an Actors page item (step 22): {@link PersonListItemResponse} (normal mode) or
 * {@link FullPersonListItemResponse} (full mode, with {@code hasHiddenEntries}).
 */
public sealed interface PersonListItemView permits PersonListItemResponse, FullPersonListItemResponse {

	PersonView person();

	long entryCount();

	LatestEntryResponse latest();

}
