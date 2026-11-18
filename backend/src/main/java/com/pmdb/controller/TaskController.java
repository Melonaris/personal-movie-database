package com.pmdb.controller;

import com.pmdb.controller.dto.entry.EntryRequest;
import com.pmdb.controller.dto.task.TaskResponse;
import com.pmdb.controller.dto.task.TasksResponse;
import com.pmdb.controller.mapper.EntryMapper;
import com.pmdb.controller.mapper.TaskMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.service.TaskService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tasks (computed: entries with missing fields that need input). Only entries the session may see; a hidden entry in
 * normal mode answers exactly like a nonexistent one.
 * <ul>
 * <li>{@code GET /api/tasks?field=&page=&size=}: the counts per field and one page of tasks ({@code field}: only
 * entries missing that field)</li>
 * <li>{@code PATCH /api/entries/{id}/fields} with an {@link EntryRequest}: answers some fields, exactly like
 * {@code PATCH /api/entries/{id}} (only the properties present change); returns what is left of the task</li>
 * </ul>
 */
@RestController
public class TaskController {

	private final TaskService tasks;

	private final TaskMapper mapper;

	private final EntryMapper entryMapper;

	public TaskController(TaskService tasks, TaskMapper mapper, EntryMapper entryMapper) {
		this.tasks = tasks;
		this.mapper = mapper;
		this.entryMapper = entryMapper;
	}

	@GetMapping("/api/tasks")
	public TasksResponse list(SessionContext ctx, @RequestParam(required = false) String field,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "" + TaskService.DEFAULT_SIZE) int size) {
		return mapper.toResponse(ctx, tasks.inbox(ctx, field, page, size));
	}

	@PatchMapping("/api/entries/{id}/fields")
	public TaskResponse complete(SessionContext ctx, @PathVariable UUID id, @Valid @RequestBody EntryRequest request) {
		return mapper.toResponse(ctx, tasks.complete(ctx, id, entryMapper.toInput(ctx, request)));
	}

}
