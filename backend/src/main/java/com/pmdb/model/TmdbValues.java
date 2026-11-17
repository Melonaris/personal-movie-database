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
				seriesStatus, filtered, seasons);
	}

}
