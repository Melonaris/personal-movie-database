package com.pmdb.controller.dto.task;

import com.pmdb.controller.dto.entry.EntryView;
import java.util.List;

/**
 * One open task: the entry in the session's shape and the keys of its fields that still need input (empty once the
 * task is done).
 */
public record TaskResponse(EntryView entry, List<String> missingFields) {
}
