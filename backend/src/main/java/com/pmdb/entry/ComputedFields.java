package com.pmdb.entry;

import com.pmdb.fields.FieldValue;
import com.pmdb.model.enums.WatchthroughStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Values of the read-only computed fields, for a batch of entries the caller already loaded through
 * {@link EntryRepository} (so only visible entries are ever asked for):
 * <ul>
 * <li>{@code lastWatched}: the latest {@code watch_event.watched_on} (movies)</li>
 * <li>{@code seasonCount} / {@code totalEpisodes}: count and sum of the {@code series_season} rows (series)</li>
 * <li>{@code watchthroughStatus}: the status of the IN_PROGRESS watchthrough, otherwise of the most recently
 * created one (series)</li>
 * </ul>
 * Without data the value is MISSING. Whether a computed field applies to the entry's type is decided by the mapper.
 */
@Component
@Transactional(readOnly = true)
public class ComputedFields {

	@PersistenceContext
	private EntityManager em;

	/** Entry id → computed field key → value. Only entries with at least one value appear. */
	public Map<UUID, Map<String, FieldValue>> load(Collection<UUID> entryIds) {
		Map<UUID, Map<String, FieldValue>> result = new HashMap<>();
		if (entryIds.isEmpty()) {
			return result;
		}
		List<UUID> ids = List.copyOf(entryIds);
		for (Object[] row : em.createQuery(
				"select w.entry.id, max(w.watchedOn) from WatchEvent w where w.entry.id in :ids group by w.entry.id",
				Object[].class).setParameter("ids", ids).getResultList()) {
			put(result, (UUID) row[0], "lastWatched", (LocalDate) row[1]);
		}
		for (Object[] row : em.createQuery("select s.entryId, count(s), sum(s.episodeCount) from SeriesSeason s"
				+ " where s.entryId in :ids group by s.entryId", Object[].class).setParameter("ids", ids).getResultList()) {
			put(result, (UUID) row[0], "seasonCount", ((Number) row[1]).intValue());
			put(result, (UUID) row[0], "totalEpisodes", ((Number) row[2]).intValue());
		}
		Map<UUID, Object[]> latest = new LinkedHashMap<>();
		for (Object[] row : em.createQuery(
				"select w.entry.id, w.status, w.createdAt from Watchthrough w where w.entry.id in :ids", Object[].class)
			.setParameter("ids", ids)
			.getResultList()) {
			latest.merge((UUID) row[0], row, ComputedFields::preferred);
		}
		latest.forEach((id, row) -> put(result, id, "watchthroughStatus", ((WatchthroughStatus) row[1]).name()));
		return result;
	}

	/** IN_PROGRESS wins; otherwise the most recently created watchthrough. */
	private static Object[] preferred(Object[] a, Object[] b) {
		boolean aRunning = a[1] == WatchthroughStatus.IN_PROGRESS;
		boolean bRunning = b[1] == WatchthroughStatus.IN_PROGRESS;
		if (aRunning != bRunning) {
			return aRunning ? a : b;
		}
		return ((Instant) a[2]).isAfter((Instant) b[2]) ? a : b;
	}

	private static void put(Map<UUID, Map<String, FieldValue>> result, UUID id, String key, Object value) {
		if (value != null) {
			result.computeIfAbsent(id, k -> new HashMap<>()).put(key, FieldValue.known(value));
		}
	}

}
