package com.pmdb.model;

import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * What TMDB knows about one movie or series, mapped to the entry's fields (see {@code TmdbMapper}). A null value means
 * TMDB doesn't provide it. {@code runtimeMinutes} is for movies only; {@code seriesStatus} and {@code seasons} for
 * series only. The {@code TmdbService} filters {@code genres} for the session before anything leaves the service
 * layer. {@code adultOrSoftcore}: TMDB flags the title {@code adult} or {@code softcore}, so the full-mode preview
 * pre-ticks "hidden" (no field; normal mode never sees it, and never sees an adult title at all).
 */
public record TmdbValues(EntryType type, int tmdbId, String title, String originalTitle, LocalDate releaseDate,
		String description, String posterPath, Integer runtimeMinutes, SeriesStatus seriesStatus,
		List<GenreRef> genres, List<SeasonInfo> seasons, boolean adultOrSoftcore) {

	public TmdbValues {
		genres = genres == null ? null : List.copyOf(genres);
		seasons = seasons == null ? null : List.copyOf(seasons);
	}

	/** A genre: its TMDB id (null for a genre typed in by hand) and name. */
	public record GenreRef(Integer tmdbGenreId, String name) {
	}

	/** The genres; empty when there are none (or when this is a diff side without genres). */
	@Override
	public List<GenreRef> genres() {
		return genres == null ? List.of() : genres;
	}

	/** The genre names, in TMDB's order; null when this value set carries no genres (a diff side without them). */
	public List<String> genreNames() {
		return genres == null ? null : genres.stream().map(GenreRef::name).toList();
	}

	public TmdbValues withGenres(List<GenreRef> filtered) {
		return new TmdbValues(type, tmdbId, title, originalTitle, releaseDate, description, posterPath, runtimeMinutes,
				seriesStatus, filtered, seasons, adultOrSoftcore);
	}

	/**
	 * Only the values of the given field keys (the keys of {@code TmdbService.FIELDS}: {@code genre} for the genres,
	 * {@code seasons} for the seasons, sorted by number); everything else null. {@code type}, {@code tmdbId} and
	 * {@code adultOrSoftcore} always stay. A diff side, so it carries exactly the differing fields.
	 */
	public TmdbValues only(Set<String> keys) {
		return new TmdbValues(type, tmdbId, keys.contains("title") ? title : null,
				keys.contains("originalTitle") ? originalTitle : null, keys.contains("releaseDate") ? releaseDate : null,
				keys.contains("description") ? description : null, keys.contains("posterPath") ? posterPath : null,
				keys.contains("runtimeMinutes") ? runtimeMinutes : null,
				keys.contains("seriesStatus") ? seriesStatus : null, keys.contains("genre") ? genres() : null,
				keys.contains("seasons") ? bySeasonNumber(seasons) : null, adultOrSoftcore);
	}

	/** The seasons sorted by season number; empty for null. */
	public static List<SeasonInfo> bySeasonNumber(List<SeasonInfo> seasons) {
		return seasons == null ? List.of()
				: seasons.stream().sorted(Comparator.comparingInt(SeasonInfo::seasonNumber)).toList();
	}

}
