package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.repository.spec.VisibilitySpecs;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** {@link WatchEventAggregates}: {@code max(watched_on)} per entry, grouped, with the entry's visibility. */
class WatchEventAggregatesImpl implements WatchEventAggregates {

	private final EntityManager em;

	WatchEventAggregatesImpl(EntityManager em) {
		this.em = em;
	}

	@Override
	public List<LastWatched> lastWatched(SessionContext ctx, Collection<UUID> entryIds) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		if (entryIds.isEmpty()) {
			return List.of();
		}
		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<LastWatched> query = cb.createQuery(LastWatched.class);
		Root<WatchEvent> event = query.from(WatchEvent.class);
		Path<Entry> entry = event.get("entry");
		Path<UUID> entryId = entry.get("id");
		query.select(cb.construct(LastWatched.class, entryId, cb.greatest(event.<LocalDate>get("watchedOn"))))
			.where(entryId.in(entryIds), VisibilitySpecs.ownerVisibleTo(ctx, entry, cb))
			.groupBy(entryId);
		return em.createQuery(query).getResultList();
	}

}
