package com.pmdb.entry;

import com.pmdb.entry.EntryDtos.EntryView;
import com.pmdb.entry.EntryDtos.EntryWrite;
import com.pmdb.entry.EntryDtos.Page;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.fields.FieldRegistry;
import com.pmdb.fields.FieldStateService;
import com.pmdb.fields.FieldValue;
import com.pmdb.fields.RegisteredField.Kind;
import com.pmdb.fields.RegisteredField;
import com.pmdb.model.EntryListQuery;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.enums.EntrySort;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.field.FieldState;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.spec.EntrySpecs;
import com.pmdb.security.SessionContext;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort.Order;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.PredicateSpecification;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Entry create, read, update and list. Every write goes through {@link FieldStateService} (column fields) and
 * {@link EntryLabels} (tags and genres), so field states stay consistent. In normal mode {@code hidden} is never
 * read, written or mentioned; hidden entries are reported as not found.
 */
@Service
@Transactional
public class EntryService {

	private final EntryRepository entries;

	private final FieldRegistry registry;

	private final FieldStateService fieldStates;

	private final EntryLabels labels;

	private final EntryMapper mapper;

	public EntryService(EntryRepository entries, FieldRegistry registry, FieldStateService fieldStates,
			EntryLabels labels, EntryMapper mapper) {
		this.entries = entries;
		this.registry = registry;
		this.fieldStates = fieldStates;
		this.labels = labels;
		this.mapper = mapper;
	}

	@Transactional(readOnly = true)
	public EntryView get(SessionContext ctx, UUID id) {
		return mapper.toView(ctx, load(ctx, id));
	}

	@Transactional(readOnly = true)
	public Page<EntryView> list(SessionContext ctx, EntryListQuery query) {
		Specification<Entry> filter = Specification.where(EntrySpecs.ofType(query.type()))
			.and(EntrySpecs.quickFilter(query.filter()))
			// the "only hidden / only visible" filter exists in full mode only
			.and(ctx.fullAccess() ? EntrySpecs.hiddenIs(query.hidden()) : PredicateSpecification.unrestricted());
		org.springframework.data.domain.Page<Entry> page = entries.findLive(ctx, filter,
				PageRequest.of(query.page(), query.size(), sortOf(query.sort())));
		return new Page<>(mapper.toViews(ctx, page.getContent()), page.getTotalElements(), query.page(), query.size());
	}

	private static Sort sortOf(EntrySort sort) {
		Order id = Order.asc("id");
		Order title = Order.asc("title").ignoreCase();
		return switch (sort) {
			case TITLE -> Sort.by(title, id);
			case CREATED -> Sort.by(Order.desc("createdAt"), id);
			case UPDATED -> Sort.by(Order.desc("updatedAt"), id);
			case RELEASE_DATE -> Sort.by(Order.desc("releaseDate").nullsLast(), title, id);
		};
	}

	/**
	 * Creates an entry. {@code type} and {@code title} are required, and every applicable field that needs input must
	 * be given a value or be marked unknown, so a new entry starts without a task.
	 */
	public EntryView create(SessionContext ctx, EntryWrite write) {
		boolean full = ctx.fullAccess();
		EntryType type = parseType(write.fields().get("type"), full);
		Entry entry = new Entry(type, null);
		Map<String, String> errors = apply(ctx, entry, write.fields());
		if (!write.fields().containsKey("title")) {
			errors.put("title", "Title is required");
		}
		if (errors.isEmpty()) {
			for (RegisteredField f : fieldStates.missingInput(entry, full)) {
				errors.put(f.key(), f.label() + " needs a value or must be marked unknown");
			}
		}
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
		// a normal-mode entry is always visible
		entry.setHidden(full && Boolean.TRUE.equals(write.hidden()));
		entries.save(entry);
		return mapper.toView(ctx, entry);
	}

	/** Changes the given fields; fields that are left out stay as they are. A MISSING result is allowed (task). */
	public EntryView update(SessionContext ctx, UUID id, EntryWrite write) {
		Entry entry = load(ctx, id);
		Map<String, String> errors = apply(ctx, entry, write.fields());
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
		if (ctx.fullAccess() && write.hidden() != null && write.hidden() != entry.isHidden()) {
			entry.setHidden(write.hidden());
			entry.touch();
		}
		return mapper.toView(ctx, entry);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Trash
	// -----------------------------------------------------------------------------------------------------------------

	/** Soft delete: the entry moves to the trash and disappears from lists, search, tasks and counts. */
	public void moveToTrash(SessionContext ctx, UUID id) {
		load(ctx, id).setDeletedAt(Instant.now());
	}

	@Transactional(readOnly = true)
	public Page<EntryView> trash(SessionContext ctx, int page, int size) {
		int p = Math.max(0, page);
		int s = Math.clamp(size, 1, EntryListQuery.MAX_SIZE);
		org.springframework.data.domain.Page<Entry> trash = entries.findTrash(ctx,
				PageRequest.of(p, s, Sort.by(Order.desc("deletedAt"), Order.asc("id"))));
		return new Page<>(mapper.toViews(ctx, trash.getContent()), trash.getTotalElements(), p, s);
	}

	public EntryView restore(SessionContext ctx, UUID id) {
		Entry entry = entries.findInTrash(ctx, id).orElseThrow(NotFoundException::new);
		entry.setDeletedAt(null);
		entry.touch();
		return mapper.toView(ctx, entry);
	}

	/** Deletes an entry in the trash for good, with everything attached to it. */
	public void deletePermanently(SessionContext ctx, UUID id) {
		if (!entries.deletePermanently(ctx, id)) {
			throw new NotFoundException();
		}
	}

	/** Deletes everything in the trash the session can see; in normal mode hidden entries in the trash stay. */
	public void emptyTrash(SessionContext ctx) {
		entries.emptyTrash(ctx);
	}

	Entry load(SessionContext ctx, UUID id) {
		return entries.findLive(ctx, id).orElseThrow(NotFoundException::new);
	}

	/**
	 * Validates and applies every input and returns the errors; with errors the caller must throw, so the transaction
	 * rolls back. Column fields go through FieldStateService, tags and genres through EntryLabels.
	 */
	private Map<String, String> apply(SessionContext ctx, Entry entry, Map<String, FieldValue> inputs) {
		Map<String, FieldValue> columns = new LinkedHashMap<>();
		Map<String, FieldValue> joins = new LinkedHashMap<>();
		inputs.forEach((key, value) -> {
			boolean join = registry.find(key, ctx.fullAccess()).map(f -> f.kind() == Kind.JOIN).orElse(false);
			(join ? joins : columns).put(key, value);
		});
		Map<String, String> errors = new LinkedHashMap<>();
		try {
			// validates everything first and changes nothing on an error
			fieldStates.applyAll(entry, columns, ctx.fullAccess());
		}
		catch (FieldValidationException e) {
			errors.putAll(e.errors());
		}
		EntryLabels.Prepared prepared = labels.prepare(ctx, entry, joins, errors);
		if (errors.isEmpty()) {
			prepared.applyTo(entry);
		}
		// with errors the caller throws, which rolls back any column change made above
		return errors;
	}

	private EntryType parseType(FieldValue input, boolean full) {
		RegisteredField typeField = registry.find("type", full).orElseThrow();
		if (input == null || input.state() != FieldState.KNOWN || input.value() == null) {
			throw new FieldValidationException("type", "Type is required");
		}
		return (EntryType) fieldStates.convert(typeField, input.value());
	}

}
