package com.pmdb.model;

import java.util.List;

/**
 * One open task: an entry with the fields that still need input. There is one task per entry, however many migrations
 * added its missing fields.
 *
 * @param entry the entry, prepared for the session
 * @param missingFields the keys of its MISSING fields that need input, in field order
 */
public record Task(EntryWithStates entry, List<String> missingFields) {

	public Task {
		missingFields = List.copyOf(missingFields);
	}

}
