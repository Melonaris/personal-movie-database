package com.pmdb.repository.spec;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.model.enums.WatchthroughStatus;
import jakarta.persistence.criteria.Join;
import java.util.Collection;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/**
 * Building blocks for the watch data and seasons: rows of an entity with an {@code entry} association (watch events,
 * watchthroughs, seasons). The hidden filter comes from {@link VisibilitySpecs#entryVisibleTo} /
 * {@link VisibilitySpecs#ownerVisibleTo}, which the repository methods always add.
 */
public final class WatchSpecs {

	private WatchSpecs() {
	}

	/** Rows of the given entry. */
	public static <T> Specification<T> ofEntry(UUID entryId) {
		return (root, query, cb) -> cb.equal(root.get("entry").get("id"), entryId);
	}

	/** Rows of any of the given entries. */
	public static <T> Specification<T> ofEntries(Collection<UUID> entryIds) {
		return (root, query, cb) -> root.get("entry").get("id").in(entryIds);
	}

	/** The row with this id. */
	public static <T> Specification<T> hasId(UUID id) {
		return (root, query, cb) -> cb.equal(root.get("id"), id);
	}

	/** Rows of an entry that is not in the trash. */
	public static <T> Specification<T> ofLiveEntry() {
		return (root, query, cb) -> cb.isNull(root.get("entry").get("deletedAt"));
	}

	/** IN_PROGRESS watchthroughs. */
	public static Specification<Watchthrough> running() {
		return (root, query, cb) -> cb.equal(root.get("status"), WatchthroughStatus.IN_PROGRESS);
	}

	/**
	 * Watchthroughs of a live (not trashed) entry the session may see, with the entry fetched in the same query
	 * ("Continue watching" shows it).
	 */
	@SuppressWarnings("unchecked")
	public static Specification<Watchthrough> ofLiveEntryVisibleTo(SessionContext ctx) {
		return (root, query, cb) -> {
			Join<Watchthrough, Entry> entry = Long.class.equals(query.getResultType()) ? root.join("entry")
					: (Join<Watchthrough, Entry>) root.<Watchthrough, Entry>fetch("entry");
			return cb.and(cb.isNull(entry.get("deletedAt")), VisibilitySpecs.ownerVisibleTo(ctx, entry, cb));
		};
	}

}
