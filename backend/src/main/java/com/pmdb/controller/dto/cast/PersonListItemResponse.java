package com.pmdb.controller.dto.cast;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * An Actors page item in normal mode (step 22): the actor in the session's shape ({@link PersonResponse}), the count of
 * live entries the session can see with a role of it, and the newest of them ({@code latest}, absent when none). No
 * {@code hasHiddenEntries} or {@code hidden} property at all (full mode: {@link FullPersonListItemResponse}).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PersonListItemResponse(PersonView person, long entryCount, LatestEntryResponse latest)
		implements PersonListItemView {
}
