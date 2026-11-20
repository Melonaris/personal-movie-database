package com.pmdb.service;

import com.pmdb.model.ExportedEntry;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.SeriesSeason;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.SeriesSeasonRepository;
import com.pmdb.repository.WatchEventRepository;
import com.pmdb.repository.WatchthroughRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The JSON export (plan.md: Backup &amp; export): every live entry the session may see with its watch events,
 * watchthroughs, seasons, tags, genres and unknown markers. Normal mode gets no hidden entry, no hidden tag or genre
 * and nothing that was read through a hidden entry; full mode gets everything. Trashed entries are not exported.
 */
@Service
@Transactional(readOnly = true)
public class ExportService {

	/**
	 * Oldest first; entries with the same creation time by title ignoring case, then by id, so every export of the same
	 * data has the same order (review R48; the import gives file entries without a creation time increasing ones).
	 */
	private static final Sort OLDEST_FIRST = Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("title").ignoreCase(),
			Sort.Order.asc("id"));

	private final EntryRepository entries;

	private final LabelService labels;

	private final SeriesSeasonRepository seasons;

	private final WatchEventRepository watchEvents;

	private final WatchthroughRepository watchthroughs;

	public ExportService(EntryRepository entries, LabelService labels, SeriesSeasonRepository seasons,
			WatchEventRepository watchEvents, WatchthroughRepository watchthroughs) {
		this.entries = entries;
		this.labels = labels;
		this.seasons = seasons;
		this.watchEvents = watchEvents;
		this.watchthroughs = watchthroughs;
	}

	/** All entries the session may see, oldest first. */
	public List<ExportedEntry> export(SessionContext ctx) {
		List<Entry> live = entries.findAllLive(ctx, Specification.unrestricted(), OLDEST_FIRST);
		Map<UUID, List<SeriesSeason>> seasonsByEntry = byEntry(seasons.findAllVisible(ctx), SeriesSeason::getEntryId);
		Map<UUID, List<WatchEvent>> eventsByEntry = byEntry(watchEvents.findAllVisible(ctx), e -> e.getEntry().getId());
		Map<UUID, List<Watchthrough>> throughsByEntry = byEntry(watchthroughs.findAllVisible(ctx),
				w -> w.getEntry().getId());
		return live.stream()
			.map(e -> new ExportedEntry(e, e.getUnknownFields(), labels.visibleTags(ctx, e), labels.visibleGenres(ctx, e),
					seasonInfos(seasonsByEntry.getOrDefault(e.getId(), List.of())),
					eventsByEntry.getOrDefault(e.getId(), List.of()), throughsByEntry.getOrDefault(e.getId(), List.of())))
			.toList();
	}

	private static List<SeasonInfo> seasonInfos(List<SeriesSeason> rows) {
		return rows.stream().map(s -> new SeasonInfo(s.getSeasonNumber(), s.getEpisodeCount())).toList();
	}

	private static <T> Map<UUID, List<T>> byEntry(List<T> rows, Function<T, UUID> entryId) {
		return rows.stream().collect(Collectors.groupingBy(entryId));
	}

}
