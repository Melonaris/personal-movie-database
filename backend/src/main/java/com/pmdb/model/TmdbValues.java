package com.pmdb.model;

import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import java.time.LocalDate;
import java.util.List;

/**
 * What TMDB knows about one movie or series, mapped to the entry's fields (see {@code TmdbMapper}). A null value means
 * TMDB doesn't provide it. {@code runtimeMinutes} is for movies only; {@code seriesStatus} and {@code seasons} for
 * series only. The {@code TmdbService} filters {@code genres} for the session before anything leaves the service
 * layer.
 */
public record TmdbValues(EntryType type, int tmdbId, String title, String originalTitle, LocalDate releaseDate,
		String description, String posterPath, Integer runtimeMinutes, SeriesStatus seriesStatus,
		List<GenreRef> genres, List<SeasonInfo> seasons) {

	public TmdbValues {
		genres = genres == null ? List.of() : List.copyOf(genres);
		seasons = seasons == null ? null : List.copyOf(seasons);
	}

	/** A TMDB genre: its TMDB id and name. */
	public record GenreRef(int tmdbGenreId, String name) {
	}

	/** The genre names, in TMDB's order. */
	public List<String> genreNames() {
		return genres.stream().map(GenreRef::name).toList();
	}

	public TmdbValues withGenres(List<GenreRef> filtered) {
		return new TmdbValues(type, tmdbId, title, originalTitle, releaseDate, description, posterPath, runtimeMinutes,
				seriesStatus, filtered, seasons);
	}

}
