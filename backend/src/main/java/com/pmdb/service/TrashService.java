package com.pmdb.service;

import com.pmdb.exception.NotFoundException;
import com.pmdb.model.EntryListQuery;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.entity.Entry;
import com.pmdb.repository.EntryRepository;
import com.pmdb.security.SessionContext;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort.Order;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The trash. Hidden filtering applies here too: in normal mode hidden entries in the trash are neither listed,
 * restored, deleted nor emptied, and answer like nonexistent ones.
 */
@Service
@Transactional
public class TrashService {

	private final EntryRepository entries;

	private final EntryService entryService;

	public TrashService(EntryRepository entries, EntryService entryService) {
		this.entries = entries;
		this.entryService = entryService;
	}

	/** Soft delete: the entry moves to the trash and disappears from lists, search, tasks and counts. */
	public void moveToTrash(SessionContext ctx, UUID id) {
		entryService.load(ctx, id).setDeletedAt(Instant.now());
	}

	/** One page of the trash the session may see, most recently deleted first. */
	@Transactional(readOnly = true)
	public Page<EntryWithStates> list(SessionContext ctx, int page, int size) {
		PageRequest request = PageRequest.of(Math.max(0, page), Math.clamp(size, 1, EntryListQuery.MAX_SIZE),
				Sort.by(Order.desc("deletedAt"), Order.asc("id")));
		return entryService.withStates(ctx, entries.findTrash(ctx, request));
	}

	public EntryWithStates restore(SessionContext ctx, UUID id) {
		Entry entry = entries.findInTrash(ctx, id).orElseThrow(NotFoundException::new);
		entry.setDeletedAt(null);
		entry.touch();
		return entryService.withStates(ctx, entry);
	}

	/** Deletes an entry in the trash for good, with everything attached to it. */
	public void deletePermanently(SessionContext ctx, UUID id) {
		if (!entries.deletePermanently(ctx, id)) {
			throw new NotFoundException();
		}
	}

	/** Deletes everything in the trash the session can see; in normal mode hidden entries in the trash stay. */
	public void empty(SessionContext ctx) {
		entries.emptyTrash(ctx);
	}

}
