package com.pmdb.controller.dto.watch;

import com.pmdb.controller.dto.entry.EntryView;

/** A series with its watchthrough in progress; the entry has the shape of the session's mode. */
public record ContinueWatchingResponse(EntryView entry, WatchthroughResponse watchthrough) {
}
