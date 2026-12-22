package com.pmdb.service;

import com.pmdb.model.SeasonInfo;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.EpisodeRelease;
import com.pmdb.model.entity.SeriesCheck;
import com.pmdb.model.entity.SeriesSeason;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import com.pmdb.model.tmdb.TmdbSeries;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.EpisodeReleaseRepository;
import com.pmdb.repository.SeriesCheckRepository;
import com.pmdb.repository.SeriesSeasonRepository;
import com.pmdb.repository.WatchthroughRepository;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes what the daily episode check found for one series (step 35, plan.md → Feature 26): the episode counts of its
 * seasons and the airing status, nothing else. The one place where TMDB changes an entry without the user choosing it.
 * <ul>
 * <li><b>First check = correction:</b> the counts become the released ones, also downwards, but never below the position
 * of one of its watchthroughs. A typed season 0 stays (TMDB's specials never count).</li>
 * <li><b>Every later check only raises:</b> a count goes up or a season is added; nothing is lowered or removed. With a
 * notification service configured, what came out is recorded in the same transaction ({@link EpisodeRelease}) and sent
 * after the run ({@link EpisodeMessageService}).</li>
 * </ul>
 */
@Service
public class EpisodeUpdateService {

	private final EntryRepository entries;

	private final SeriesSeasonRepository seasons;

	private final WatchthroughRepository watchthroughs;

	private final SeriesCheckRepository checks;

	private final EpisodeReleaseRepository releases;

	private final ReleasedEpisodes releasedEpisodes;

	private final NotifyClient notify;

	private final Clock clock;

	public EpisodeUpdateService(EntryRepository entries, SeriesSeasonRepository seasons,
			WatchthroughRepository watchthroughs, SeriesCheckRepository checks, EpisodeReleaseRepository releases,
			ReleasedEpisodes releasedEpisodes, NotifyClient notify, Clock clock) {
		this.entries = entries;
		this.seasons = seasons;
		this.watchthroughs = watchthroughs;
		this.checks = checks;
		this.releases = releases;
		this.releasedEpisodes = releasedEpisodes;
		this.notify = notify;
		this.clock = clock;
	}

	/**
	 * Brings one series up to date with TMDB's answer for {@code tmdbId}. Nothing happens when the entry was trashed or
	 * got another TMDB id since it was picked. Returns whether the entry changed.
	 */
	@Transactional
	public boolean apply(SessionContext ctx, UUID entryId, int tmdbId, TmdbSeries series) {
		Entry entry = entries.findLive(ctx, entryId)
			.filter(e -> e.getType() == EntryType.SERIES && Integer.valueOf(tmdbId).equals(e.getTmdbId()))
			.orElse(null);
		if (entry == null) {
			return false;
		}
		SeriesCheck check = checks.findForEntry(ctx, entryId).orElse(null);
		Map<Integer, Integer> current = new TreeMap<>();
		seasons.findForEntry(ctx, entryId).forEach(s -> current.put(s.getSeasonNumber(), s.getEpisodeCount()));

		Map<Integer, Integer> target = check == null ? corrected(ctx, entryId, current, series) : raised(current, series);
		boolean changed = !target.equals(current);
		if (changed) {
			seasons.replace(ctx, entryId,
					target.entrySet().stream().map(s -> new SeriesSeason(entryId, s.getKey(), s.getValue())).toList());
			if (check != null && notify.configured()) {
				record(entry, current, target);
			}
		}
		changed |= followStatus(entry, series);
		if (changed) {
			entry.touch();
		}

		if (check == null) {
			check = new SeriesCheck(entryId);
		}
		check.checked(clock.instant(), isFinished(entry, series) && releasedEpisodes.nothingDatedToCome(series));
		checks.save(check);
		return changed;
	}

	/** One release per raised or added season: the episodes after the count so far. */
	private void record(Entry entry, Map<Integer, Integer> before, Map<Integer, Integer> after) {
		after.forEach((season, count) -> {
			int known = before.getOrDefault(season, 0);
			if (count > known) {
				releases.save(new EpisodeRelease(entry, season, known + 1, count, clock.instant()));
			}
		});
	}

	/** The released counts; the current ones when TMDB lists no episodes at all (it has nothing to correct them from). */
	private Map<Integer, Integer> corrected(SessionContext ctx, UUID entryId, Map<Integer, Integer> current,
			TmdbSeries series) {
		if (ReleasedEpisodes.seasonsWithEpisodes(series).isEmpty()) {
			return current;
		}
		Map<Integer, Integer> target = new TreeMap<>();
		if (current.containsKey(0)) {
			target.put(0, current.get(0));
		}
		for (SeasonInfo s : releasedEpisodes.seasons(series)) {
			target.put(s.seasonNumber(), s.episodeCount());
		}
		for (Watchthrough w : watchthroughs.findForEntry(ctx, entryId)) {
			if (w.getCurrentSeason() != null && w.getCurrentSeason() > 0 && w.getCurrentEpisode() != null) {
				target.merge(w.getCurrentSeason(), w.getCurrentEpisode(), Math::max);
			}
		}
		return target;
	}

	/** The current counts, each raised to the released one where that is higher. */
	private Map<Integer, Integer> raised(Map<Integer, Integer> current, TmdbSeries series) {
		Map<Integer, Integer> target = new TreeMap<>(current);
		List<SeasonInfo> released = releasedEpisodes.seasons(series);
		if (released != null) {
			released.forEach(s -> target.merge(s.seasonNumber(), s.episodeCount(), Math::max));
		}
		return target;
	}

	/** The airing status follows TMDB's when TMDB has one; one the user marked unknown stays unknown. */
	private static boolean followStatus(Entry entry, TmdbSeries series) {
		SeriesStatus status = TmdbMapper.seriesStatus(series.status());
		if (status == null || status == entry.getSeriesStatus() || entry.getUnknownFields().contains("seriesStatus")) {
			return false;
		}
		entry.setSeriesStatus(status);
		return true;
	}

	/** Ended or canceled for TMDB; for the entry when TMDB has no status. */
	private static boolean isFinished(Entry entry, TmdbSeries series) {
		SeriesStatus status = TmdbMapper.seriesStatus(series.status());
		return (status == null ? entry.getSeriesStatus() : status) instanceof SeriesStatus s && s.isFinished();
	}

}
