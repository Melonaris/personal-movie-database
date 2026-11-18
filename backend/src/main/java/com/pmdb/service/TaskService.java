package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.EntryInput;
import com.pmdb.model.EntryListQuery;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.SessionContext;
import com.pmdb.model.Task;
import com.pmdb.model.TaskInbox;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.field.FieldMetadata;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.spec.EntrySpecs;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tasks are computed, not stored (plan.md, Feature 1): an open task is a live entry with at least one MISSING field
 * among the fields that apply to its type and need input ({@link FieldMetadata#createsTask()}). The query goes through
 * the {@link EntryRepository} methods that take the {@link SessionContext}, so hidden and trashed entries never have
 * tasks in normal mode and are never counted.
 * <p>
 * A task is completed through the normal field update: each field is answered on its own (a value or unknown), so
 * partial work is kept and the task shrinks.
 */
@Service
@Transactional(readOnly = true)
public class TaskService {

	/** The error for a {@code field} filter that has no tasks; the same for a field the mode doesn't know. */
	static final String NO_TASK_FIELD = "is not a field that needs input";

	public static final int DEFAULT_SIZE = 50;

	/** Stable order for the inbox and the quick-fill: title, then id. */
	private static final Sort ORDER = Sort.by(Order.asc("title").ignoreCase(), Order.asc("id"));

	private final FieldMetadataService metadata;

	private final FieldStateService fieldStates;

	private final EntryRepository entries;

	private final EntryService entryService;

	public TaskService(FieldMetadataService metadata, FieldStateService fieldStates, EntryRepository entries,
			EntryService entryService) {
		this.metadata = metadata;
		this.fieldStates = fieldStates;
		this.entries = entries;
		this.entryService = entryService;
	}

	/**
	 * The counts per field and one page of tasks. {@code field} null or blank = all tasks, otherwise only entries missing that
	 * field (a field that has no tasks, or that the mode doesn't know, is a 400 {@code field}).
	 */
	public TaskInbox inbox(SessionContext ctx, String field, int page, int size) {
		List<FieldMetadata> fields = taskFields(ctx);
		List<FieldMetadata> selected = field == null || field.isBlank() ? fields : List.of(taskField(ctx, field));
		List<TaskInbox.FieldCount> counts = fields.stream()
			.map(f -> new TaskInbox.FieldCount(f.key(), entries.countLive(ctx, EntrySpecs.fieldIsMissing(ctx, f))))
			.filter(c -> c.count() > 0)
			.toList();
		PageRequest request = PageRequest.of(Math.max(0, page), Math.clamp(size, 1, EntryListQuery.MAX_SIZE), ORDER);
		Page<Entry> found = entries.findLive(ctx, EntrySpecs.hasOpenTask(ctx, selected), request);
		List<Task> tasks = entryService.withStates(ctx, found.getContent()).stream().map(e -> task(ctx, e)).toList();
		return new TaskInbox(counts, new PageImpl<>(tasks, found.getPageable(), found.getTotalElements()));
	}

	/**
	 * Answers some of the entry's fields: exactly {@code PATCH /api/entries/{id}} (only the fields the input mentions
	 * change), returning what is left of the task. A hidden entry in normal mode is not found.
	 */
	@Transactional
	public Task complete(SessionContext ctx, UUID id, EntryInput input) {
		return task(ctx, entryService.update(ctx, id, input));
	}

	private Task task(SessionContext ctx, EntryWithStates e) {
		return new Task(e, fieldStates.missingInput(e.entry().getType(), e.fieldStates(), ctx.fullAccess())
			.stream()
			.map(FieldMetadata::key)
			.toList());
	}

	/** The fields of the session's mode that can make up a task, in field order. */
	private List<FieldMetadata> taskFields(SessionContext ctx) {
		return metadata.fields(ctx.fullAccess()).stream().filter(FieldMetadata::createsTask).toList();
	}

	private FieldMetadata taskField(SessionContext ctx, String key) {
		return metadata.find(key, ctx.fullAccess())
			.filter(FieldMetadata::createsTask)
			.orElseThrow(() -> new FieldValidationException("field", NO_TASK_FIELD));
	}

}
