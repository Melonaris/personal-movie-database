package com.pmdb.service;

import com.pmdb.exception.NotFoundException;
import com.pmdb.model.EntryListQuery;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.repository.EntryRepository;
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

	private final CollectionService collections;

	public TrashService(EntryRepository entries, EntryService entryService, CollectionService collections) {
		this.entries = entries;
		this.entryService = entryService;
		this.collections = collections;
	}

	/**
	 * Soft delete: the entry moves to the trash and disappears from lists, search, tasks and counts. It keeps its
	 * collection memberships (step 28), like its tags; a restore brings them back.
	 */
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

	/**
	 * Deletes an entry in the trash for good, with everything attached to it; a collection it leaves empty is deleted
	 * by the removal rule, hidden ones included (step 28, plan.md → Feature 20, decision 5).
	 */
	public void deletePermanently(SessionContext ctx, UUID id) {
		collections.deleteFromTrash(ctx, id, () -> {
			if (!entries.deletePermanently(ctx, id)) {
				throw new NotFoundException();
			}
		});
	}

	/**
	 * Deletes everything in the trash the session can see; in normal mode hidden entries in the trash stay. Collections
	 * left empty go by the removal rule, hidden ones included (whichever mode empties them).
	 */
	public void empty(SessionContext ctx) {
		collections.deleteFromTrash(ctx, null, () -> entries.emptyTrash(ctx));
	}

}
