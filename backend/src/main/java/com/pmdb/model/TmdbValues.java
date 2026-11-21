package com.pmdb.model;

import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * What TMDB knows about one movie or series, mapped to the entry's fields (see {@code TmdbMapper}). A null value means
 * TMDB doesn't provide it. {@code runtimeMinutes} is for movies only; {@code seriesStatus} and {@code seasons} for
 * series only. The {@code TmdbService} filters {@code genres} and {@code cast} for the session before anything leaves
 * the service layer. {@code adultOrSoftcore}: TMDB flags the title {@code adult} or {@code softcore}, so the full-mode
 * preview pre-ticks "hidden" (no field; normal mode never sees it, and never sees an adult title at all).
 * <p>
 * {@code cast} (step 13): the actors of the title with their roles, sorted by billing order (no field: only offered for
 * ticking, plan.md → Feature 5). Empty when TMDB sent no cast.
 */
public record TmdbValues(EntryType type, int tmdbId, String title, String originalTitle, LocalDate releaseDate,
		String description, String posterPath, Integer runtimeMinutes, SeriesStatus seriesStatus,
		List<GenreRef> genres, List<SeasonInfo> seasons, boolean adultOrSoftcore, List<CastMember> cast) {

	public TmdbValues {
		genres = genres == null ? null : List.copyOf(genres);
		seasons = seasons == null ? null : List.copyOf(seasons);
		cast = cast == null ? List.of() : List.copyOf(cast);
	}

	/** A genre: its TMDB id (null for a genre typed in by hand) and name. */
	public record GenreRef(Integer tmdbGenreId, String name) {
	}

	/**
	 * One actor of TMDB's cast: TMDB's person id and name, the billing order (the lowest of the actor's credits; null
	 * when TMDB has none), TMDB's profile photo path (null when TMDB has none or flags the person {@code adult},
	 * decision D3) and the roles, each its own row.
	 */
	public record CastMember(int tmdbPersonId, String name, Integer order, String profilePath, List<Role> roles) {

		public CastMember {
			roles = List.copyOf(roles);
		}

	}

	/**
	 * One TMDB role: its key ({@code credit_id}, or {@code <credit_id>#<n>} for the n-th character of a split text),
	 * the character without "(voice)" (null = none), whether TMDB marks it a voice role, and for series the episode
	 * count.
	 */
	public record Role(String tmdbRoleKey, String character, boolean voice, Integer episodeCount) {
	}

	/** A TMDB role found by its key, with its actor. */
	public record CastRef(CastMember member, Role role) {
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
				seriesStatus, filtered, seasons, adultOrSoftcore, cast);
	}

	public TmdbValues withCast(List<CastMember> filtered) {
		return new TmdbValues(type, tmdbId, title, originalTitle, releaseDate, description, posterPath, runtimeMinutes,
				seriesStatus, genres, seasons, adultOrSoftcore, filtered);
	}

	/** The TMDB role with this key and its actor, if the title has one (any role, not only the first 20 actors'). */
	public Optional<CastRef> role(String tmdbRoleKey) {
		for (CastMember member : cast) {
			for (Role role : member.roles()) {
				if (role.tmdbRoleKey().equals(tmdbRoleKey)) {
					return Optional.of(new CastRef(member, role));
				}
			}
		}
		return Optional.empty();
	}

	/**
	 * Only the values of the given field keys (the keys of {@code TmdbService.FIELDS}: {@code genre} for the genres,
	 * {@code seasons} for the seasons, sorted by number); everything else null, and no cast (the cast is no field).
	 * {@code type}, {@code tmdbId} and {@code adultOrSoftcore} always stay. A diff side, so it carries exactly the
	 * differing fields.
	 */
	public TmdbValues only(Set<String> keys) {
		return new TmdbValues(type, tmdbId, keys.contains("title") ? title : null,
				keys.contains("originalTitle") ? originalTitle : null, keys.contains("releaseDate") ? releaseDate : null,
				keys.contains("description") ? description : null, keys.contains("posterPath") ? posterPath : null,
				keys.contains("runtimeMinutes") ? runtimeMinutes : null,
				keys.contains("seriesStatus") ? seriesStatus : null, keys.contains("genre") ? genres() : null,
				keys.contains("seasons") ? bySeasonNumber(seasons) : null, adultOrSoftcore, List.of());
	}

	/** The seasons sorted by season number; empty for null. */
	public static List<SeasonInfo> bySeasonNumber(List<SeasonInfo> seasons) {
		return seasons == null ? List.of()
				: seasons.stream().sorted(Comparator.comparingInt(SeasonInfo::seasonNumber)).toList();
	}

}
