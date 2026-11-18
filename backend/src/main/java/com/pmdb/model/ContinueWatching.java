package com.pmdb.model;

/** One row of "Continue watching": a series and its IN_PROGRESS watchthrough. */
public record ContinueWatching(EntryWithStates entry, WatchthroughInfo watchthrough) {
}
