package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.ContinueWatching;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.WatchthroughInfo;
import com.pmdb.model.Watchthroughs;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.SeriesSeason;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.repository.SeriesSeasonRepository;
import com.pmdb.repository.WatchthroughRepository;
import com.pmdb.security.SessionContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Series progress. A watchthrough is one pass through a series: it starts IN_PROGRESS (at most one per series, also
 * enforced by a partial unique index), its progress ({@code currentSeason} / {@code currentEpisode}) is checked against
 * the {@code series_season} rows when there are any (free entry otherwise), and it ends FINISHED or ABANDONED. Starting
 * one sets the status to WATCHED ({@link FieldStateService#markWatched}). A hidden entry in normal mode is reported as
 * not found, and "Continue watching" never lists it.
 */
@Service
@Transactional
public class WatchthroughService {

	private final EntryService entries;

	private final WatchthroughRepository watchthroughs;

	private final SeriesSeasonRepository seasons;

	private final FieldStateService fieldStates;

	public WatchthroughService(EntryService entries, WatchthroughRepository watchthroughs,
			SeriesSeasonRepository seasons, FieldStateService fieldStates) {
		this.entries = entries;
		this.watchthroughs = watchthroughs;
		this.seasons = seasons;
		this.fieldStates = fieldStates;
	}

	/** The watchthroughs of a series, newest first, with the seasons (empty for a movie). */
	@Transactional(readOnly = true)
	public Watchthroughs list(SessionContext ctx, UUID entryId) {
		Entry entry = entries.load(ctx, entryId);
		List<SeriesSeason> rows = seasons.findForEntry(ctx, entry.getId());
		return new Watchthroughs(
				watchthroughs.findForEntry(ctx, entry.getId()).stream().map(w -> info(w, rows)).toList(),
				rows.stream().map(s -> new SeasonInfo(s.getSeasonNumber(), s.getEpisodeCount())).toList());
	}

	/**
	 * Series with an IN_PROGRESS watchthrough, most recently started first. Only entries the session may see. The
	 * seasons of all of them come from one query.
	 */
	@Transactional(readOnly = true)
	public List<ContinueWatching> continueWatching(SessionContext ctx) {
		List<Watchthrough> running = watchthroughs.findAllRunning(ctx);
		List<Entry> series = running.stream().map(Watchthrough::getEntry).toList();
		List<EntryWithStates> withStates = entries.withStates(ctx, series);
		Map<UUID, List<SeriesSeason>> seasonsByEntry = seasons
			.findForEntries(ctx, series.stream().map(Entry::getId).toList())
			.stream()
			.collect(Collectors.groupingBy(SeriesSeason::getEntryId));
		List<ContinueWatching> result = new ArrayList<>();
		for (int i = 0; i < running.size(); i++) {
			Watchthrough w = running.get(i);
			result.add(new ContinueWatching(withStates.get(i),
					info(w, seasonsByEntry.getOrDefault(w.getEntry().getId(), List.of()))));
		}
		return result;
	}

	/** Starts a watchthrough ({@code startedOn} defaults to today), optionally with its first progress. */
	public WatchthroughInfo start(SessionContext ctx, UUID entryId, LocalDate startedOn, Integer season,
			Integer episode) {
		Entry entry = requireSeries(entries.load(ctx, entryId));
		if (watchthroughs.findRunning(ctx, entry.getId()).isPresent()) {
			throw new FieldValidationException("status", "There is already a watchthrough in progress");
		}
		List<SeriesSeason> rows = seasons.findForEntry(ctx, entry.getId());
		checkProgress(rows, season, episode);
		Watchthrough w = new Watchthrough(entry, startedOn == null ? LocalDate.now() : startedOn);
		w.setCurrentSeason(season);
		w.setCurrentEpisode(episode);
		watchthroughs.saveAndFlush(w); // the partial unique index is the last line of defence
		fieldStates.markWatched(entry);
		return info(w, rows);
	}

	/** Sets where the viewer is now; both null clears the progress. Only for a watchthrough in progress. */
	public WatchthroughInfo updateProgress(SessionContext ctx, UUID entryId, UUID id, Integer season,
			Integer episode) {
		Entry entry = entries.load(ctx, entryId);
		Watchthrough w = inProgress(ctx, entry, id);
		List<SeriesSeason> rows = seasons.findForEntry(ctx, entry.getId());
		checkProgress(rows, season, episode);
		w.setCurrentSeason(season);
		w.setCurrentEpisode(episode);
		return info(w, rows);
	}

	/** Ends a watchthrough in progress as FINISHED ({@code finishedOn} defaults to today). */
	public WatchthroughInfo finish(SessionContext ctx, UUID entryId, UUID id, LocalDate finishedOn) {
		return end(ctx, entryId, id, finishedOn, WatchthroughStatus.FINISHED);
	}

	/** Ends a watchthrough in progress as ABANDONED ({@code finishedOn} defaults to today). */
	public WatchthroughInfo abandon(SessionContext ctx, UUID entryId, UUID id, LocalDate finishedOn) {
		return end(ctx, entryId, id, finishedOn, WatchthroughStatus.ABANDONED);
	}

	public void delete(SessionContext ctx, UUID entryId, UUID id) {
		Entry entry = entries.load(ctx, entryId);
		watchthroughs.remove(ctx, watchthroughs.findOwned(ctx, entry.getId(), id).orElseThrow(NotFoundException::new));
	}

	private WatchthroughInfo end(SessionContext ctx, UUID entryId, UUID id, LocalDate finishedOn,
			WatchthroughStatus status) {
		Entry entry = entries.load(ctx, entryId);
		Watchthrough w = inProgress(ctx, entry, id);
		LocalDate date = finishedOn == null ? LocalDate.now() : finishedOn;
		if (w.getStartedOn() != null && date.isBefore(w.getStartedOn())) {
			throw new FieldValidationException("finishedOn", "must not be before the start date");
		}
		w.setStatus(status);
		w.setFinishedOn(date);
		return info(w, seasons.findForEntry(ctx, entry.getId()));
	}

	private Watchthrough inProgress(SessionContext ctx, Entry entry, UUID id) {
		Watchthrough w = watchthroughs.findOwned(ctx, entry.getId(), id).orElseThrow(NotFoundException::new);
		if (w.getStatus() != WatchthroughStatus.IN_PROGRESS) {
			throw new FieldValidationException("status", "The watchthrough is not in progress");
		}
		return w;
	}

	private static Entry requireSeries(Entry entry) {
		if (entry.getType() != EntryType.SERIES) {
			throw new FieldValidationException("type", "Watchthroughs are for series only");
		}
		return entry;
	}

	/**
	 * Season and episode go together. With season data the season must exist and the episode must not exceed its
	 * episode count (S2E5 needs a season 2 with at least 5 episodes); without season data any values are accepted.
	 */
	private static void checkProgress(List<SeriesSeason> rows, Integer season, Integer episode) {
		if (season == null && episode == null) {
			return;
		}
		Map<String, String> errors = new LinkedHashMap<>();
		if (season == null) {
			errors.put("currentSeason", "is required with currentEpisode");
		}
		else if (season < 0) {
			errors.put("currentSeason", "must be at least 0");
		}
		if (episode == null) {
			errors.put("currentEpisode", "is required with currentSeason");
		}
		else if (episode < 1) {
			errors.put("currentEpisode", "must be at least 1");
		}
		if (errors.isEmpty() && !rows.isEmpty()) {
			SeriesSeason s = rows.stream().filter(r -> r.getSeasonNumber() == season).findFirst().orElse(null);
			if (s == null) {
				errors.put("currentSeason", "Season " + season + " does not exist");
			}
			else if (episode > s.getEpisodeCount()) {
				errors.put("currentEpisode", "Season " + season + " has only " + s.getEpisodeCount() + " episodes");
			}
		}
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
	}

	/** Adds the episode numbers, where the season data allows. */
	private static WatchthroughInfo info(Watchthrough w, List<SeriesSeason> rows) {
		if (rows.isEmpty()) {
			return new WatchthroughInfo(w, null, null, null);
		}
		int total = rows.stream().mapToInt(SeriesSeason::getEpisodeCount).sum();
		Integer season = w.getCurrentSeason();
		Integer episode = w.getCurrentEpisode();
		if (season == null || episode == null) {
			return new WatchthroughInfo(w, null, null, total);
		}
		Integer inSeason = rows.stream()
			.filter(r -> r.getSeasonNumber() == season)
			.map(SeriesSeason::getEpisodeCount)
			.findFirst()
			.orElse(null);
		int before = rows.stream()
			.filter(r -> r.getSeasonNumber() < season)
			.mapToInt(SeriesSeason::getEpisodeCount)
			.sum();
		return new WatchthroughInfo(w, inSeason, before + episode, total);
	}

}
