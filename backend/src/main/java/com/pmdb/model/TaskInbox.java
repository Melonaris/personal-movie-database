package com.pmdb.model;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * The task inbox: how many entries miss each field, and one page of tasks.
 *
 * @param fields per field that needs input, how many entries the session may see miss it; only fields with at least
 * one, in field order
 * @param tasks one page of tasks (only entries missing the selected field, if one was selected)
 */
public record TaskInbox(List<FieldCount> fields, Page<Task> tasks) {

	public TaskInbox {
		fields = List.copyOf(fields);
	}

	/** How many entries miss the field {@code key}. */
	public record FieldCount(String key, long count) {
	}

}
