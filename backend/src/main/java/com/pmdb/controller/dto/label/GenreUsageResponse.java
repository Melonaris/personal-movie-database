package com.pmdb.controller.dto.label;

/**
 * One row of the Genres page: the genre (a {@link LabelResponse} in normal mode, a {@link FullLabelResponse} with
 * {@code hidden} in full mode) and the count of live entries the session can see that carry it.
 */
public record GenreUsageResponse(LabelView genre, long entryCount) {
}
