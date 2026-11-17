package com.pmdb.entry;

import com.pmdb.fields.FieldValue;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.repository.SeriesSeasonRepository;
import com.pmdb.repository.WatchEventRepository;
import com.pmdb.repository.WatchthroughRepository.StatusRow;
import com.pmdb.repository.WatchthroughRepository;
import com.pmdb.security.SessionContext;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Values of the read-only computed fields, for a batch of entries the caller already loaded for the session (the
 * queries filter on the session's visibility again):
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

	private final WatchEventRepository watchEvents;

	private final SeriesSeasonRepository seasons;

	private final WatchthroughRepository watchthroughs;

	public ComputedFields(WatchEventRepository watchEvents, SeriesSeasonRepository seasons,
			WatchthroughRepository watchthroughs) {
		this.watchEvents = watchEvents;
		this.seasons = seasons;
		this.watchthroughs = watchthroughs;
	}

	/** Entry id → computed field key → value. Only entries with at least one value appear. */
	public Map<UUID, Map<String, FieldValue>> load(SessionContext ctx, Collection<UUID> entryIds) {
		Map<UUID, Map<String, FieldValue>> result = new HashMap<>();
		if (entryIds.isEmpty()) {
			return result;
		}
		List<UUID> ids = List.copyOf(entryIds);
		watchEvents.lastWatched(ctx, ids).forEach(r -> put(result, r.getEntryId(), "lastWatched", r.getLastWatched()));
		seasons.totals(ctx, ids).forEach(r -> {
			put(result, r.getEntryId(), "seasonCount", (int) r.getSeasonCount());
			put(result, r.getEntryId(), "totalEpisodes", (int) r.getTotalEpisodes());
		});
		Map<UUID, StatusRow> latest = new LinkedHashMap<>();
		watchthroughs.statuses(ctx, ids).forEach(r -> latest.merge(r.getEntryId(), r, ComputedFields::preferred));
		latest.forEach((id, row) -> put(result, id, "watchthroughStatus", row.getStatus().name()));
		return result;
	}

	/** IN_PROGRESS wins; otherwise the most recently created watchthrough. */
	private static StatusRow preferred(StatusRow a, StatusRow b) {
		boolean aRunning = a.getStatus() == WatchthroughStatus.IN_PROGRESS;
		boolean bRunning = b.getStatus() == WatchthroughStatus.IN_PROGRESS;
		if (aRunning != bRunning) {
			return aRunning ? a : b;
		}
		return a.getCreatedAt().isAfter(b.getCreatedAt()) ? a : b;
	}

	private static void put(Map<UUID, Map<String, FieldValue>> result, UUID id, String key, Object value) {
		if (value != null) {
			result.computeIfAbsent(id, k -> new HashMap<>()).put(key, FieldValue.known(value));
		}
	}

}
