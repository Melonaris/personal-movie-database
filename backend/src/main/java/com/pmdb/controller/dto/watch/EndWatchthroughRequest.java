package com.pmdb.controller.dto.watch;

import java.time.LocalDate;

/** Ends a watchthrough (finish or abandon); {@code finishedOn} defaults to today. The body is optional. */
public record EndWatchthroughRequest(LocalDate finishedOn) {
}
