package com.pmdb.service;

import com.pmdb.model.ComputedValues;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.repository.SeriesSeasonRepository;
import com.pmdb.repository.WatchEventRepository;
import com.pmdb.repository.WatchthroughRepository.StatusRow;
import com.pmdb.repository.WatchthroughRepository;
import com.pmdb.security.SessionContext;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The read-only computed fields, for a batch of entries already loaded for the session (the queries filter on the
 * session's visibility again):
 * <ul>
 * <li>{@code lastWatched}: the latest {@code watch_event.watched_on} (movies)</li>
 * <li>{@code seasonCount} / {@code totalEpisodes}: count and sum of the {@code series_season} rows (series)</li>
 * <li>{@code watchthroughStatus}: the status of the IN_PROGRESS watchthrough, otherwise of the most recently
 * created one (series)</li>
 * </ul>
 * One query each for the whole batch. Whether a computed field applies to the entry's type is decided by the field
 * metadata.
 */
@Service
@Transactional(readOnly = true)
public class ComputedValuesService {

	private final WatchEventRepository watchEvents;

	private final SeriesSeasonRepository seasons;

	private final WatchthroughRepository watchthroughs;

	public ComputedValuesService(WatchEventRepository watchEvents, SeriesSeasonRepository seasons,
			WatchthroughRepository watchthroughs) {
		this.watchEvents = watchEvents;
		this.seasons = seasons;
		this.watchthroughs = watchthroughs;
	}

	/** Entry id → computed values; entries without any data get {@link ComputedValues#NONE}. */
	public Map<UUID, ComputedValues> load(SessionContext ctx, Collection<UUID> entryIds) {
		Map<UUID, ComputedValues> result = new HashMap<>();
		if (entryIds.isEmpty()) {
			return result;
		}
		List<UUID> ids = List.copyOf(entryIds);
		Map<UUID, LocalDate> lastWatched = new HashMap<>();
		watchEvents.lastWatched(ctx, ids).forEach(r -> lastWatched.put(r.getEntryId(), r.getLastWatched()));
		Map<UUID, int[]> totals = new HashMap<>();
		seasons.totals(ctx, ids)
			.forEach(r -> totals.put(r.getEntryId(),
					new int[] { (int) r.getSeasonCount(), (int) r.getTotalEpisodes() }));
		Map<UUID, StatusRow> latest = new LinkedHashMap<>();
		watchthroughs.statuses(ctx, ids).forEach(r -> latest.merge(r.getEntryId(), r, ComputedValuesService::preferred));
		for (UUID id : ids) {
			int[] t = totals.get(id);
			StatusRow w = latest.get(id);
			result.put(id, new ComputedValues(lastWatched.get(id), t == null ? null : t[0], t == null ? null : t[1],
					w == null ? null : w.getStatus()));
		}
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

}
