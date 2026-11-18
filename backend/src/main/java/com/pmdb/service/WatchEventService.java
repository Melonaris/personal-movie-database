package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.model.enums.EntryType;
import com.pmdb.repository.WatchEventRepository;
import com.pmdb.security.SessionContext;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The watch log of a movie: one {@code watch_event} per viewing, so rewatches work. "Last watched" is the latest
 * {@code watched_on} (computed, see {@link ComputedValuesService}). Logging a viewing sets the status to WATCHED
 * ({@link FieldStateService#markWatched}); deleting one never changes the status back. A hidden entry in normal mode
 * is reported as not found, like in {@link EntryService}.
 */
@Service
@Transactional
public class WatchEventService {

	private final EntryService entries;

	private final WatchEventRepository events;

	private final FieldStateService fieldStates;

	public WatchEventService(EntryService entries, WatchEventRepository events, FieldStateService fieldStates) {
		this.entries = entries;
		this.events = events;
		this.fieldStates = fieldStates;
	}

	/** The viewings of an entry, newest first (empty for a series). */
	@Transactional(readOnly = true)
	public List<WatchEvent> list(SessionContext ctx, UUID entryId) {
		Entry entry = entries.load(ctx, entryId);
		return events.findForEntry(ctx, entry.getId());
	}

	/** Logs a viewing of a movie; {@code watchedOn} defaults to today. */
	public WatchEvent add(SessionContext ctx, UUID entryId, LocalDate watchedOn, String note) {
		Entry entry = entries.load(ctx, entryId);
		if (entry.getType() != EntryType.MOVIE) {
			throw new FieldValidationException("type", "Watch events are for movies only");
		}
		WatchEvent event = events
			.save(new WatchEvent(entry, watchedOn == null ? LocalDate.now() : watchedOn, clean(note)));
		fieldStates.markWatched(entry);
		return event;
	}

	/** Changes the date and note of a viewing. */
	public WatchEvent update(SessionContext ctx, UUID entryId, UUID eventId, LocalDate watchedOn, String note) {
		Entry entry = entries.load(ctx, entryId);
		WatchEvent event = events.findOwned(ctx, entry.getId(), eventId).orElseThrow(NotFoundException::new);
		if (watchedOn == null) {
			throw new FieldValidationException("watchedOn", "is required");
		}
		event.setWatchedOn(watchedOn);
		event.setNote(clean(note));
		return event;
	}

	public void delete(SessionContext ctx, UUID entryId, UUID eventId) {
		Entry entry = entries.load(ctx, entryId);
		events.remove(ctx, events.findOwned(ctx, entry.getId(), eventId).orElseThrow(NotFoundException::new));
	}

	/** Trimmed; blank counts as no note. */
	private static String clean(String note) {
		return note == null || note.isBlank() ? null : note.strip();
	}

}
