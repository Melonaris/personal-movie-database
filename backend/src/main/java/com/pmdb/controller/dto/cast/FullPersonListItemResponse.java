package com.pmdb.controller.dto.cast;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * An Actors page item in full mode (step 22): {@link PersonListItemResponse} plus {@code hasHiddenEntries}, whether the
 * actor has a role on at least one live hidden entry (the muted mark and the Only hidden filter read it; the amber
 * mark reads {@code person.hidden}).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FullPersonListItemResponse(PersonView person, long entryCount, LatestEntryResponse latest,
		boolean hasHiddenEntries) implements PersonListItemView {
}
