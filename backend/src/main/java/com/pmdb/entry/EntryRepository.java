package com.pmdb.entry;

import com.pmdb.auth.SessionContext;
import com.pmdb.model.EntryListQuery;
import com.pmdb.model.enums.EntrySort;
import com.pmdb.model.entity.Entry;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import java.util.List;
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

	/** One page of non-deleted entries the session may see. */
	public List<Entry> list(SessionContext ctx, EntryListQuery query) {
		String jpql = "select e from Entry e" + where(ctx, query) + orderBy(query.sort());
		return params(em.createQuery(jpql, Entry.class), query).setFirstResult(query.page() * query.size())
			.setMaxResults(query.size())
			.getResultList();
	}

	/** The total for {@link #list}: hidden entries are never counted in normal mode. */
	public long count(SessionContext ctx, EntryListQuery query) {
		return params(em.createQuery("select count(e) from Entry e" + where(ctx, query), Long.class), query)
			.getSingleResult();
	}

	private static String where(SessionContext ctx, EntryListQuery query) {
		StringBuilder w = new StringBuilder(" where e.deletedAt is null").append(visibleOnly(ctx, "e"));
		if (query.type() != null) {
			w.append(" and e.type = :type");
		}
		if (ctx.fullAccess() && query.hidden() != null) {
			w.append(query.hidden() ? " and e.hidden = true" : " and e.hidden = false");
		}
		switch (query.filter()) {
			case WATCHLIST -> w.append(" and e.status = com.pmdb.model.enums.EntryStatus.WANT_TO_WATCH");
			case WATCHED -> w.append(" and e.status = com.pmdb.model.enums.EntryStatus.WATCHED");
			case STATUS_NEEDS_INPUT -> w.append(" and e.status is null and 'status' not member of e.unknownFields");
			case ALL -> {
			}
		}
		return w.toString();
	}

	private static String orderBy(EntrySort sort) {
		return switch (sort) {
			case TITLE -> " order by lower(e.title), e.id";
			case CREATED -> " order by e.createdAt desc, e.id";
			case UPDATED -> " order by e.updatedAt desc, e.id";
			case RELEASE_DATE -> " order by e.releaseDate desc nulls last, lower(e.title), e.id";
		};
	}

	private static <T> TypedQuery<T> params(TypedQuery<T> q, EntryListQuery query) {
		if (query.type() != null) {
			q.setParameter("type", query.type());
		}
		return q;
	}

	/** One page of the trash the session may see, most recently deleted first. */
	public List<Entry> trash(SessionContext ctx, int page, int size) {
		return em
			.createQuery("select e from Entry e where e.deletedAt is not null" + visibleOnly(ctx, "e")
					+ " order by e.deletedAt desc, e.id", Entry.class)
			.setFirstResult(page * size)
			.setMaxResults(size)
			.getResultList();
	}

	/** Size of the trash the session may see. */
	public long trashCount(SessionContext ctx) {
		return em.createQuery("select count(e) from Entry e where e.deletedAt is not null" + visibleOnly(ctx, "e"),
				Long.class)
			.getSingleResult();
	}

	/**
	 * Permanently deletes one entry in the trash; watch events, watchthroughs, seasons, tag / genre links and unknown
	 * markers go with it via {@code ON DELETE CASCADE}. Returns whether a row was deleted.
	 */
	@Transactional
	public boolean deletePermanently(SessionContext ctx, UUID id) {
		em.flush();
		int n = em.createNativeQuery("delete from entry e where e.id = :id and e.deleted_at is not null"
				+ visibleOnly(ctx, "e")).setParameter("id", id).executeUpdate();
		em.clear();
		return n > 0;
	}

	/** Permanently deletes everything in the trash the session may see; returns how many entries. */
	@Transactional
	public int emptyTrash(SessionContext ctx) {
		em.flush();
		int n = em.createNativeQuery("delete from entry e where e.deleted_at is not null" + visibleOnly(ctx, "e"))
			.executeUpdate();
		em.clear();
		return n;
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
