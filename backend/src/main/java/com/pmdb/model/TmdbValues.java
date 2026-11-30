package com.pmdb.model;

import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What TMDB knows about one movie or series, mapped to the entry's fields (see {@code TmdbMapper}). A null value means
 * TMDB doesn't provide it. {@code runtimeMinutes} is for movies only; {@code seriesStatus} and {@code seasons} for
 * series only. The {@code TmdbService} filters {@code genres} and {@code cast} for the session before anything leaves
 * the service layer. {@code adultOrSoftcore}: TMDB flags the title {@code adult} or {@code softcore}, so the full-mode
 * preview pre-ticks "hidden" (no field; normal mode never sees it, and never sees an adult title at all).
 * <p>
 * {@code cast} (step 13): the actors of the title with their roles, sorted by billing order (no field: only offered for
 * ticking, plan.md → Feature 5). Empty when TMDB sent no cast.
 * <p>
 * {@code composers} (step 15): the composer candidates from TMDB's crew, best first (plan.md → Feature 6); a field
 * ({@code composer}) the user picks one of. On the entry's side of a diff, its one composer.
 * <p>
 * {@code trailer} (step 16): the YouTube key of TMDB's trailer, picked from its videos (plan.md → Feature 7); null when
 * TMDB has none. On the entry's side of a diff, its own trailer.
 * <p>
 * {@code directors} (step 20, movies only; null for a series) and {@code creators} (series only; null for a movie):
 * TMDB's candidates in TMDB's order (plan.md → Feature 11), fields the user ticks some of. On the entry's side of a
 * diff, its own list.
 * <p>
 * {@code studios} (step 21, both types) and {@code networks} (series only; null for a movie): TMDB's production
 * companies and networks in TMDB's order (plan.md → Feature 12), label fields the user ticks some of. The
 * {@code TmdbService} leaves out the ones whose label is hidden from the session. On the entry's side of a diff, its own
 * labels the session may see.
 * <p>
 * {@code keywords} (step 34): TMDB's keywords in TMDB's order, one per id and per name ignoring case (plan.md →
 * Feature 25); no field, only offered as tags to keep or click away. Empty when TMDB sent none, and on a diff side.
 */
public record TmdbValues(EntryType type, int tmdbId, String title, String originalTitle, LocalDate releaseDate,
		String description, String posterPath, Integer runtimeMinutes, SeriesStatus seriesStatus,
		List<GenreRef> genres, List<SeasonInfo> seasons, boolean adultOrSoftcore, List<CastMember> cast,
		List<ComposerRef> composers, String trailer, List<FilmmakerRef> directors, List<FilmmakerRef> creators,
		List<CompanyRef> studios, List<CompanyRef> networks, List<KeywordRef> keywords) {

	public TmdbValues {
		keywords = keywords == null ? List.of() : List.copyOf(keywords);
		studios = studios == null ? null : List.copyOf(studios);
		networks = networks == null ? null : List.copyOf(networks);
		genres = genres == null ? null : List.copyOf(genres);
		composers = composers == null ? null : List.copyOf(composers);
		directors = directors == null ? null : List.copyOf(directors);
		creators = creators == null ? null : List.copyOf(creators);
		seasons = seasons == null ? null : List.copyOf(seasons);
		cast = cast == null ? List.of() : List.copyOf(cast);
	}

	/** A genre: its TMDB id (null for a genre typed in by hand) and name. */
	public record GenreRef(Integer tmdbGenreId, String name) {
	}

	/** A composer (step 15): its TMDB person id (null for one typed in by hand) and name. */
	public record ComposerRef(Integer tmdbPersonId, String name) {
	}

	/** A director or creator (step 20): its TMDB person id (null for one typed in by hand) and name. */
	public record FilmmakerRef(Integer tmdbPersonId, String name) {
	}

	/** A studio or network (step 21): its TMDB id (null for one typed in by hand) and name. */
	public record CompanyRef(Integer tmdbId, String name) {
	}

	/** A TMDB keyword (step 34): its TMDB id and name; offered as a tag, linked by its name. */
	public record KeywordRef(int tmdbId, String name) {
	}

	/** The studios, or null when this value set carries none (a diff side without them). */
	public List<CompanyRef> studiosIfCarried() {
		return studios;
	}

	/** The studios in TMDB's order; empty when there are none (or when the value set carries none). */
	@Override
	public List<CompanyRef> studios() {
		return studios == null ? List.of() : studios;
	}

	/** The networks (series), or null when this value set carries none (a movie, a diff side without them). */
	public List<CompanyRef> networksIfCarried() {
		return networks;
	}

	/** The networks in TMDB's order; empty when there are none (or when the value set carries none). */
	@Override
	public List<CompanyRef> networks() {
		return networks == null ? List.of() : networks;
	}

	/** The directors (movies), or null when this value set carries none (a series, a diff side without them). */
	public List<FilmmakerRef> directorsIfCarried() {
		return directors;
	}

	/** The directors in TMDB's order; empty when there are none (or when the value set carries none). */
	@Override
	public List<FilmmakerRef> directors() {
		return directors == null ? List.of() : directors;
	}

	/** The creators (series), or null when this value set carries none (a movie, a diff side without them). */
	public List<FilmmakerRef> creatorsIfCarried() {
		return creators;
	}

	/** The creators in TMDB's order; empty when there are none (or when the value set carries none). */
	@Override
	public List<FilmmakerRef> creators() {
		return creators == null ? List.of() : creators;
	}

	/** The composers, or null when this value set carries none (a diff side without them). */
	public List<ComposerRef> composersIfCarried() {
		return composers;
	}

	/** The composers; empty when there are none (or when this is a diff side without them). */
	@Override
	public List<ComposerRef> composers() {
		return composers == null ? List.of() : composers;
	}

	/**
	 * One actor of TMDB's cast: TMDB's person id and name, the billing order (the lowest of the actor's credits; null
	 * when TMDB has none), TMDB's profile photo path (null when TMDB has none, decision D3) and the roles, each its own row.
	 */
	public record CastMember(int tmdbPersonId, String name, Integer order, String profilePath, List<Role> roles) {

		public CastMember {
			roles = List.copyOf(roles);
		}

		public CastMember withRoles(List<Role> changed) {
			return new CastMember(tmdbPersonId, name, order, profilePath, changed);
		}

	}

	/**
	 * One TMDB role: the character without "(voice)" (null = none; with its actor it identifies the role, review R60),
	 * whether TMDB marks it a voice role, and for series the episode count. {@code attachedRoleIds}: only on the
	 * comparison screen, the ids of the entry's roles the session may see that are this TMDB role (same actor, same
	 * character ignoring case and extra spaces); empty everywhere else.
	 */
	public record Role(String character, boolean voice, Integer episodeCount, List<UUID> attachedRoleIds) {

		public Role {
			attachedRoleIds = attachedRoleIds == null ? List.of() : List.copyOf(attachedRoleIds);
		}

		/** A TMDB role as TMDB has it (not attached to anything). */
		public Role(String character, boolean voice, Integer episodeCount) {
			this(character, voice, episodeCount, List.of());
		}

		public Role withAttached(List<UUID> roleIds) {
			return new Role(character, voice, episodeCount, roleIds);
		}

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
				seriesStatus, filtered, seasons, adultOrSoftcore, cast, composers, trailer, directors, creators, studios,
				networks, keywords);
	}

	public TmdbValues withCast(List<CastMember> filtered) {
		return new TmdbValues(type, tmdbId, title, originalTitle, releaseDate, description, posterPath, runtimeMinutes,
				seriesStatus, genres, seasons, adultOrSoftcore, filtered, composers, trailer, directors, creators, studios,
				networks, keywords);
	}

	/** Step 21: the studios and networks (each null when not carried) replaced, e.g. by the ones the session may see. */
	public TmdbValues withCompanies(List<CompanyRef> filteredStudios, List<CompanyRef> filteredNetworks) {
		return new TmdbValues(type, tmdbId, title, originalTitle, releaseDate, description, posterPath, runtimeMinutes,
				seriesStatus, genres, seasons, adultOrSoftcore, cast, composers, trailer, directors, creators,
				filteredStudios, filteredNetworks, keywords);
	}

	/** The actor of TMDB's cast with this TMDB person id, if the title has it (any actor, not only the first 20). */
	public Optional<CastMember> castMember(int tmdbPersonId) {
		return cast.stream().filter(m -> m.tmdbPersonId() == tmdbPersonId).findFirst();
	}

	/**
	 * Only the values of the given field keys (the keys of {@code TmdbService.FIELDS}: {@code genre} for the genres,
	 * {@code composer} for the composers, {@code trailer} for the trailer, {@code director} / {@code creator} for the
	 * directors / creators, {@code studio} / {@code network} for the studios / networks, {@code seasons} for the seasons,
	 * sorted by number); everything else null, and no cast and no keywords (neither is a field).
	 * {@code type}, {@code tmdbId} and {@code adultOrSoftcore} always stay. A diff side, so it carries exactly the
	 * differing fields.
	 */
	public TmdbValues only(Set<String> keys) {
		return new TmdbValues(type, tmdbId, keys.contains("title") ? title : null,
				keys.contains("originalTitle") ? originalTitle : null, keys.contains("releaseDate") ? releaseDate : null,
				keys.contains("description") ? description : null, keys.contains("posterPath") ? posterPath : null,
				keys.contains("runtimeMinutes") ? runtimeMinutes : null,
				keys.contains("seriesStatus") ? seriesStatus : null, keys.contains("genre") ? genres() : null,
				keys.contains("seasons") ? bySeasonNumber(seasons) : null, adultOrSoftcore, List.of(),
				keys.contains("composer") ? composers() : null, keys.contains("trailer") ? trailer : null,
				keys.contains("director") ? directors() : null, keys.contains("creator") ? creators() : null,
				keys.contains("studio") ? studios() : null, keys.contains("network") ? networks() : null, List.of());
	}

	/** The seasons sorted by season number; empty for null. */
	public static List<SeasonInfo> bySeasonNumber(List<SeasonInfo> seasons) {
		return seasons == null ? List.of()
				: seasons.stream().sorted(Comparator.comparingInt(SeasonInfo::seasonNumber)).toList();
	}

}
