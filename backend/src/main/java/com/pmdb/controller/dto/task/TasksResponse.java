package com.pmdb.controller.dto.task;

import java.util.List;

/**
 * {@code GET /api/tasks}: the missing values per field (only fields with at least one, in field order; never
 * filtered by {@code field}), and one page of tasks with its total (filtered by {@code field} when given).
 */
public record TasksResponse(List<TaskFieldCountResponse> fields, List<TaskResponse> items, long total, int page,
		int size) {
}
