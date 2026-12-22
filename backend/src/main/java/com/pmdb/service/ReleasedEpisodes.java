package com.pmdb.service;

import com.pmdb.model.SeasonInfo;
import com.pmdb.model.tmdb.TmdbEpisode;
import com.pmdb.model.tmdb.TmdbSeason;
import com.pmdb.model.tmdb.TmdbSeries;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Which episodes of a TMDB series count (step 35, plan.md → Feature 26 "Which episodes count"), the one place for the
 * preview, the comparison screen and the daily check:
 * <ul>
 * <li>an episode is released from the day after its {@code air_date} (before today in the server's zone);</li>
 * <li>an episode without a date is released when a later one of the series (by season and episode number) is;</li>
 * <li>the specials (season 0) and a season without a released episode are left out.</li>
 * </ul>
 */
@Component
public class ReleasedEpisodes {

	/** By season, then episode number. */
	private static final Comparator<TmdbEpisode> ORDER = Comparator.comparing(TmdbEpisode::seasonNumber)
		.thenComparing(TmdbEpisode::episodeNumber);

	private final Clock clock;

	public ReleasedEpisodes(Clock clock) {
		this.clock = clock;
	}

	/**
	 * Whether the details alone prove that every listed episode is released, so the episodes needn't be read: nothing is
	 * next, and the last aired episode is before today and the last one of the last season with episodes.
	 */
	boolean provenByDetails(TmdbSeries series) {
		TmdbEpisode last = series.lastEpisodeToAir();
		if (series.nextEpisodeToAir() != null || last == null || last.seasonNumber() == null
				|| last.episodeNumber() == null || !isPast(last)) {
			return false;
		}
		return seasonsWithEpisodes(series).stream()
			.reduce((a, b) -> b)
			.filter(s -> s.seasonNumber().equals(last.seasonNumber()) && s.episodeCount().equals(last.episodeNumber()))
			.isPresent();
	}

	/**
	 * The seasons with the number of their released episodes, by season number; null when TMDB lists no seasons at all.
	 */
	List<SeasonInfo> seasons(TmdbSeries series) {
		if (series.seasons() == null) {
			return null;
		}
		List<TmdbSeason> seasons = seasonsWithEpisodes(series);
		if (!episodesRead(seasons)) {
			requireProof(series, seasons);
			return seasons.stream().map(s -> new SeasonInfo(s.seasonNumber(), s.episodeCount())).toList();
		}
		TmdbEpisode lastReleased = seasons.stream()
			.flatMap(s -> episodes(s).stream())
			.filter(this::isPast)
			.max(ORDER)
			.orElse(null);
		return seasons.stream()
			.map(s -> new SeasonInfo(s.seasonNumber(),
					(int) episodes(s).stream().filter(e -> isReleased(e, lastReleased)).count()))
			.filter(s -> s.episodeCount() > 0)
			.toList();
	}

	/** Whether no episode with a date is still to come (one that airs today still is). */
	boolean nothingDatedToCome(TmdbSeries series) {
		TmdbEpisode next = series.nextEpisodeToAir();
		if (next != null && date(next.airDate()) != null && !isPast(next)) {
			return false;
		}
		List<TmdbSeason> seasons = seasonsWithEpisodes(series);
		if (!episodesRead(seasons)) {
			requireProof(series, seasons);
			return true;
		}
		return seasons.stream().flatMap(s -> episodes(s).stream()).allMatch(e -> date(e.airDate()) == null || isPast(e));
	}

	/** The seasons whose episodes count, by season number. */
	static List<TmdbSeason> seasonsWithEpisodes(TmdbSeries series) {
		return series.seasons() == null ? List.of()
				: series.seasons()
					.stream()
					.filter(s -> s != null && s.hasEpisodes())
					.sorted(Comparator.comparing(TmdbSeason::seasonNumber))
					.toList();
	}

	private static boolean episodesRead(List<TmdbSeason> seasons) {
		return seasons.stream().allMatch(s -> s.episodes() != null);
	}

	/** Announced episodes must never be counted silently: without the episodes, the details have to be proof enough. */
	private void requireProof(TmdbSeries series, List<TmdbSeason> seasons) {
		if (!seasons.isEmpty() && !provenByDetails(series)) {
			throw new IllegalStateException("The episodes of a TMDB series were not read");
		}
	}

	/** The season's episodes with a number, each carrying the season's own number. */
	private static List<TmdbEpisode> episodes(TmdbSeason season) {
		return season.episodes()
			.stream()
			.filter(Objects::nonNull)
			.filter(e -> e.episodeNumber() != null)
			.map(e -> new TmdbEpisode(season.seasonNumber(), e.episodeNumber(), e.airDate()))
			.toList();
	}

	private boolean isReleased(TmdbEpisode episode, TmdbEpisode lastReleased) {
		return date(episode.airDate()) != null ? isPast(episode)
				: lastReleased != null && ORDER.compare(episode, lastReleased) < 0;
	}

	/** TMDB's day has no time and no zone, and a US evening is already the next day here: released the day after. */
	private boolean isPast(TmdbEpisode episode) {
		LocalDate aired = date(episode.airDate());
		return aired != null && aired.isBefore(LocalDate.now(clock));
	}

	private static LocalDate date(String s) {
		if (s == null || s.isBlank()) {
			return null;
		}
		try {
			return LocalDate.parse(s.strip());
		}
		catch (DateTimeParseException e) {
			return null;
		}
	}

}
