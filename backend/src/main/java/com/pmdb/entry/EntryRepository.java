package com.pmdb.entry;

import com.pmdb.auth.SessionContext;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * The repository layer for entries. <b>Every method takes the {@link SessionContext} as a required parameter</b> and
 * filters on {@code hidden} explicitly in normal mode; the Hibernate filter {@code visibleOnly} is only the safety net
 * on top. Deleted entries (trash) are excluded everywhere except in the trash methods.
 * <p>
 * Queries for tags, genres, watch data, tasks and counts that don't select {@code Entry} itself also live in this
 * layer (or next to it, with the same rule), and must join to {@code entry} and filter on {@code hidden}.
 */
@Repository
@Transactional(readOnly = true)
public class EntryRepository {

	@PersistenceContext
	private EntityManager em;

	/** {@code " and e.hidden = false"} in normal mode, nothing in full mode. {@code alias} is the entry alias. */
	public static String visibleOnly(SessionContext ctx, String alias) {
		return Objects.requireNonNull(ctx, "SessionContext is required").fullAccess() ? ""
				: " and " + alias + ".hidden = false";
	}

	/** A non-deleted entry the session may see. A hidden entry in normal mode is reported exactly like a missing one. */
	public Optional<Entry> find(SessionContext ctx, UUID id) {
		return em.createQuery("select e from Entry e where e.id = :id and e.deletedAt is null" + visibleOnly(ctx, "e"),
				Entry.class)
			.setParameter("id", id)
			.getResultStream()
			.findFirst();
	}

	/** An entry in the trash the session may see. */
	public Optional<Entry> findInTrash(SessionContext ctx, UUID id) {
		return em
			.createQuery("select e from Entry e where e.id = :id and e.deletedAt is not null" + visibleOnly(ctx, "e"),
					Entry.class)
			.setParameter("id", id)
			.getResultStream()
			.findFirst();
	}

	/** Saves a new entry. In normal mode it is always visible. */
	@Transactional
	public Entry persist(SessionContext ctx, Entry entry) {
		if (!Objects.requireNonNull(ctx, "SessionContext is required").fullAccess()) {
			entry.setHidden(false);
		}
		em.persist(entry);
		return entry;
	}

}
