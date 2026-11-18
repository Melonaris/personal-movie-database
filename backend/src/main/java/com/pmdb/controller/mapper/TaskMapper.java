package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.task.TaskFieldCountResponse;
import com.pmdb.controller.dto.task.TaskResponse;
import com.pmdb.controller.dto.task.TasksResponse;
import com.pmdb.model.SessionContext;
import com.pmdb.model.Task;
import com.pmdb.model.TaskInbox;
import java.util.List;
import org.mapstruct.Mapper;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Tasks → response DTOs. The entry of a task has the session's shape ({@link EntryMapper}); the task DTOs themselves
 * carry no {@code hidden} property. An abstract class (like {@link WatchMapper}) so it can reach the entry mapper.
 */
@Mapper
public abstract class TaskMapper {

	@Autowired
	protected EntryMapper entryMapper;

	public TaskResponse toResponse(SessionContext ctx, Task task) {
		return new TaskResponse(entryMapper.toView(ctx, task.entry()), task.missingFields());
	}

	public TasksResponse toResponse(SessionContext ctx, TaskInbox inbox) {
		return new TasksResponse(toCounts(inbox.fields()),
				inbox.tasks().getContent().stream().map(t -> toResponse(ctx, t)).toList(),
				inbox.tasks().getTotalElements(), inbox.tasks().getNumber(), inbox.tasks().getSize());
	}

	public abstract List<TaskFieldCountResponse> toCounts(List<TaskInbox.FieldCount> counts);

}
