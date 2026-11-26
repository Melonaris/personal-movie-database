package com.pmdb.controller.dto.label;

/**
 * One row of the Tags page: the tag (a {@link LabelResponse} in normal mode, a {@link FullLabelResponse} with
 * {@code hidden} in full mode) and the count of live entries the session can see that carry it.
 */
public record TagUsageResponse(LabelView tag, long entryCount) {
}
