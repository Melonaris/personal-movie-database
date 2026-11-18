package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.SeriesSeason;
import com.pmdb.repository.spec.VisibilitySpecs;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** {@link SeriesSeasonAggregates}: {@code count(*)} and {@code sum(episode_count)} per entry, with its visibility. */
class SeriesSeasonAggregatesImpl implements SeriesSeasonAggregates {

	private final EntityManager em;

	SeriesSeasonAggregatesImpl(EntityManager em) {
		this.em = em;
	}

	@Override
	public List<SeasonTotals> totals(SessionContext ctx, Collection<UUID> entryIds) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		if (entryIds.isEmpty()) {
			return List.of();
		}
		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<SeasonTotals> query = cb.createQuery(SeasonTotals.class);
		Root<SeriesSeason> season = query.from(SeriesSeason.class);
		Path<Entry> entry = season.get("entry");
		Path<UUID> entryId = season.get("entryId");
		query.select(cb.construct(SeasonTotals.class, entryId, cb.count(season),
				cb.sumAsLong(season.<Integer>get("episodeCount"))))
			.where(entryId.in(entryIds), VisibilitySpecs.ownerVisibleTo(ctx, entry, cb))
			.groupBy(entryId);
		return em.createQuery(query).getResultList();
	}

}
