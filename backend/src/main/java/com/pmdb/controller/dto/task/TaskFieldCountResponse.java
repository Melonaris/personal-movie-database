package com.pmdb.controller.dto.task;

/** How many entries miss the field {@code key} (field keys as in {@code /api/fields}). */
public record TaskFieldCountResponse(String key, long count) {
}
