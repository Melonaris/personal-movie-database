package com.pmdb.controller.dto.label;

/**
 * One row of the Studios and Networks page: the studio or network (a {@link LabelResponse} in normal mode, a
 * {@link FullLabelResponse} with {@code hidden} in full mode) and the count of live entries the session can see that
 * carry it.
 */
public record CompanyUsageResponse(LabelView label, long entryCount) {
}
