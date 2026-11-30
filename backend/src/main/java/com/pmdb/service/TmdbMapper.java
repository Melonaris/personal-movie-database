package com.pmdb.service;

import com.pmdb.model.SeasonInfo;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.CastMember;
import com.pmdb.model.TmdbValues.ComposerRef;
import com.pmdb.model.TmdbValues.FilmmakerRef;
import com.pmdb.model.TmdbValues.CompanyRef;
import com.pmdb.model.TmdbValues.GenreRef;
import com.pmdb.model.TmdbValues.KeywordRef;
import com.pmdb.model.entity.CompanyLabel;
import com.pmdb.model.tmdb.TmdbCompany;
import com.pmdb.model.TmdbValues.Role;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import com.pmdb.model.tmdb.TmdbAggregateCredits;
import com.pmdb.model.tmdb.TmdbCredits;
import com.pmdb.model.tmdb.TmdbGenre;
import com.pmdb.model.tmdb.TmdbKeywords;
import com.pmdb.model.tmdb.TmdbMovie;
import com.pmdb.model.tmdb.TmdbSearchPage;
import com.pmdb.model.tmdb.TmdbSeason;
import com.pmdb.model.tmdb.TmdbSeries;
import com.pmdb.model.tmdb.TmdbVideos;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Turns TMDB responses into the entry's field values ({@link TmdbValues}):
 * <ul>
 * <li>both types: title, original title, release / first-air date, description (TMDB's overview), poster path,
 * genres</li>
 * <li>movies: runtime</li>
 * <li>series: seasons with their episode counts and the airing status</li>
 * <li>the cast (step 13): actors with their roles, from the credits appended to the details request</li>
 * <li>the studios (step 21, both types) and the networks (series)</li>
 * <li>the keywords (step 34), appended to the details request like the cast</li>
 * </ul>
 * TMDB sends {@code ""} or {@code 0} for things it doesn't know; those become null ("TMDB doesn't provide it").
 * Seasons leave out season 0 ("Specials") and announced seasons without episodes, so the computed season count is the
 * number of real seasons.
 */
@Component
public class TmdbMapper {

	public TmdbValues movie(TmdbMovie m) {
		return new TmdbValues(EntryType.MOVIE, m.id(), text(m.title()), text(m.originalTitle()), date(m.releaseDate()),
				text(m.overview()), text(m.posterPath()), positive(m.runtime()), null, genres(m.genres()), null,
				flagged(m.adult(), m.softcore()), movieCast(m.credits()), movieComposers(m.credits()), trailer(m.videos()),
				directors(m.credits()), null, companies(m.productionCompanies()), null, keywords(m.keywords()));
	}

	public TmdbValues series(TmdbSeries s) {
		return new TmdbValues(EntryType.SERIES, s.id(), text(s.name()), text(s.originalName()), date(s.firstAirDate()),
				text(s.overview()), text(s.posterPath()), null, seriesStatus(s.status()), genres(s.genres()),
				seasons(s.seasons()), flagged(s.adult(), s.softcore()), seriesCast(s.aggregateCredits()),
				seriesComposers(s.aggregateCredits()), trailer(s.videos()), null, creators(s.createdBy()),
				companies(s.productionCompanies()), companies(s.networks()), keywords(s.keywords()));
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Keywords (step 34, plan.md → Feature 25 "Source: TMDB keywords")
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * TMDB's keywords (a movie's {@code keywords}, a series' {@code results}): TMDB's order, items without an id or a
	 * name dropped, names stripped, one per id and one per name ignoring case (tags link by name ignoring case, so the
	 * list never offers the same tag twice; the first stays).
	 */
	static List<KeywordRef> keywords(TmdbKeywords raw) {
		if (raw == null) {
			return List.of();
		}
		Set<Integer> ids = new HashSet<>();
		Set<String> names = new HashSet<>();
		return raw.all()
			.stream()
			.filter(k -> k != null && k.id() != null && k.id() >= 1 && text(k.name()) != null)
			.filter(k -> ids.add(k.id()) && names.add(k.name().strip().toLowerCase(java.util.Locale.ROOT)))
			.map(k -> new KeywordRef(k.id(), k.name().strip()))
			.toList();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Studios and networks (step 21, plan.md → Feature 12 "Source: TMDB")
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Production companies or networks: TMDB's order, one per id (the first), items without an id or a name dropped,
	 * names stripped and cut to {@link CompanyLabel#MAX_NAME}.
	 */
	static List<CompanyRef> companies(List<TmdbCompany> raw) {
		if (raw == null) {
			return List.of();
		}
		Set<Integer> seen = new HashSet<>();
		return raw.stream()
			.filter(c -> c != null && c.id() != null && c.id() >= 1 && text(c.name()) != null)
			.filter(c -> seen.add(c.id()))
			.map(c -> new CompanyRef(c.id(), labelName(c.name())))
			.toList();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Directors and creators (step 20, plan.md → Feature 11 "Source: TMDB")
	// -----------------------------------------------------------------------------------------------------------------

	/** The director's job on TMDB; "Co-Director", "Assistant Director" and the other Directing jobs are other people. */
	static final String DIRECTOR_JOB = "Director";

	/** A movie's directors: the crew with job "Director", in TMDB's order, one per person. */
	static List<FilmmakerRef> directors(TmdbCredits credits) {
		if (credits == null || credits.crew() == null) {
			return List.of();
		}
		return filmmakers(credits.crew()
			.stream()
			.filter(c -> c != null && c.job() != null && c.job().strip().equals(DIRECTOR_JOB))
			.map(c -> new FilmmakerRef(c.id(), c.name()))
			.toList());
	}

	/** A series' creators: {@code created_by}, in TMDB's order, one per person. */
	static List<FilmmakerRef> creators(List<TmdbSeries.Creator> createdBy) {
		if (createdBy == null) {
			return List.of();
		}
		return filmmakers(createdBy.stream()
			.filter(java.util.Objects::nonNull)
			.map(c -> new FilmmakerRef(c.id(), c.name()))
			.toList());
	}

	/** Items without a person id or a name dropped, names cut to 300, one per person id (the first). */
	private static List<FilmmakerRef> filmmakers(List<FilmmakerRef> raw) {
		Set<Integer> seen = new HashSet<>();
		return raw.stream()
			.filter(f -> f.tmdbPersonId() != null && f.tmdbPersonId() >= 1 && text(f.name()) != null)
			.filter(f -> seen.add(f.tmdbPersonId()))
			.map(f -> new FilmmakerRef(f.tmdbPersonId(), personName(f.name())))
			.toList();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Trailer (step 16, plan.md → Feature 7 "Source: TMDB videos")
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * The order of the trailer candidates: official first, then English before a video without a language (the request
	 * asks for nothing else, {@code TmdbClient.VIDEO_LANGUAGES}), then the newest; a stable sort keeps TMDB's order
	 * after that.
	 */
	private static final Comparator<TmdbVideos.Video> TRAILER_ORDER = Comparator
		.comparing((TmdbVideos.Video v) -> !Boolean.TRUE.equals(v.official()))
		.thenComparing(v -> !"en".equalsIgnoreCase(v.language()))
		.thenComparing(v -> v.publishedAt() == null ? "" : v.publishedAt(), Comparator.reverseOrder());

	/**
	 * The key of TMDB's trailer: a YouTube video of type "Trailer" with a valid key, the first by {@link #TRAILER_ORDER};
	 * null when there is none (only teasers, only Vimeo, no videos).
	 */
	static String trailer(TmdbVideos videos) {
		if (videos == null || videos.results() == null) {
			return null;
		}
		return videos.results()
			.stream()
			.filter(v -> v != null && "YouTube".equalsIgnoreCase(v.site()) && "Trailer".equals(v.type())
					&& v.key() != null && TrailerLinks.isYouTubeKey(v.key()))
			.sorted(TRAILER_ORDER)
			.map(TmdbVideos.Video::key)
			.findFirst()
			.orElse(null);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Composers (step 15, plan.md → Feature 6 "Source: TMDB credits")
	// -----------------------------------------------------------------------------------------------------------------

	/** The composer's job on TMDB (every recorded title but one). */
	static final String COMPOSER_JOB = "Original Music Composer";

	/** The fallback when no crew member has {@link #COMPOSER_JOB}: "Music" in the Sound department (tv 61617). */
	static final String MUSIC_JOB = "Music";

	private static final String SOUND = "Sound";

	/** One crew member with a composer job: its job, the episode count of that job (series) and TMDB's position. */
	private record Candidate(int tmdbPersonId, String name, boolean composerJob, int episodes, int position) {
	}

	/** A movie's composer candidates from {@code credits.crew}. */
	private static List<ComposerRef> movieComposers(TmdbCredits credits) {
		if (credits == null || credits.crew() == null) {
			return List.of();
		}
		List<Candidate> candidates = new ArrayList<>();
		int position = 0;
		for (TmdbCredits.CrewCredit c : credits.crew()) {
			position++;
			if (c != null) {
				candidate(c.id(), c.name(), c.department(), c.job(), 0, position).ifPresent(candidates::add);
			}
		}
		return composers(candidates);
	}

	/** A series' composer candidates from {@code aggregate_credits.crew}, by the job's episode count. */
	private static List<ComposerRef> seriesComposers(TmdbAggregateCredits credits) {
		if (credits == null || credits.crew() == null) {
			return List.of();
		}
		List<Candidate> candidates = new ArrayList<>();
		int position = 0;
		for (TmdbAggregateCredits.CrewMember m : credits.crew()) {
			position++;
			if (m == null || m.jobs() == null) {
				continue;
			}
			for (TmdbAggregateCredits.Job j : m.jobs()) {
				if (j != null) {
					Integer episodes = nonNegative(j.episodeCount());
					candidate(m.id(), m.name(), m.department(), j.job(), episodes == null ? 0 : episodes, position)
						.ifPresent(candidates::add);
				}
			}
		}
		return composers(candidates);
	}

	private static java.util.Optional<Candidate> candidate(Integer id, String name, String department, String job,
			int episodes, int position) {
		if (id == null || id < 1 || text(name) == null || job == null) {
			return java.util.Optional.empty();
		}
		boolean composer = job.strip().equalsIgnoreCase(COMPOSER_JOB);
		boolean music = job.strip().equalsIgnoreCase(MUSIC_JOB) && department != null
				&& department.strip().equalsIgnoreCase(SOUND);
		return composer || music ? java.util.Optional.of(new Candidate(id, personName(name), composer, episodes, position))
				: java.util.Optional.empty();
	}

	/**
	 * The "Original Music Composer" candidates, or when there is none the "Music" ones; by episode count (most first,
	 * series), then TMDB's order; one per person.
	 */
	private static List<ComposerRef> composers(List<Candidate> candidates) {
		boolean anyComposer = candidates.stream().anyMatch(Candidate::composerJob);
		Set<Integer> seen = new HashSet<>();
		return candidates.stream()
			.filter(c -> c.composerJob() == anyComposer)
			.sorted(Comparator.comparingInt(Candidate::episodes).reversed().thenComparingInt(Candidate::position))
			.filter(c -> seen.add(c.tmdbPersonId()))
			.map(c -> new ComposerRef(c.tmdbPersonId(), c.name()))
			.toList();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Cast (step 13, plan.md → Feature 5 "Source: TMDB credits")
	// -----------------------------------------------------------------------------------------------------------------

	/** Every "(voice)" token, ignoring case and spaces inside the parentheses. */
	private static final Pattern VOICE = Pattern.compile("\\(\\s*voice\\s*\\)", Pattern.CASE_INSENSITIVE);

	/** Several characters in one text: "Austin Powers / Dr. Evil". */
	private static final String SPLIT = " / ";

	/**
	 * A movie's {@code credits.cast}: one item per credit. Credits of the same person (TMDB lists an actor with two
	 * characters as two credits) are grouped under one actor, whose order is the lowest of them; roles keep TMDB's order
	 * of the credits, a character the actor already has is left out ({@link #distinct}). No episode counts.
	 */
	private static List<CastMember> movieCast(TmdbCredits credits) {
		if (credits == null || credits.cast() == null) {
			return List.of();
		}
		Map<Integer, List<TmdbCredits.Credit>> byPerson = new LinkedHashMap<>();
		for (TmdbCredits.Credit c : credits.cast()) {
			if (c != null && c.id() != null && text(c.name()) != null) {
				byPerson.computeIfAbsent(c.id(), id -> new ArrayList<>()).add(c);
			}
		}
		List<CastMember> result = new ArrayList<>();
		for (List<TmdbCredits.Credit> list : byPerson.values()) {
			List<TmdbCredits.Credit> sorted = list.stream()
				.sorted(Comparator.comparing(TmdbCredits.Credit::order, Comparator.nullsLast(Comparator.naturalOrder())))
				.toList();
			TmdbCredits.Credit first = sorted.getFirst();
			List<Role> roles = new ArrayList<>();
			for (TmdbCredits.Credit c : sorted) {
				roles.addAll(roles(c.character(), null));
			}
			result.add(new CastMember(first.id(), personName(first.name()), first.order(),
					profilePath(sorted.stream().map(TmdbCredits.Credit::profilePath)), distinct(roles)));
		}
		return sortByOrder(result);
	}

	/**
	 * A series' {@code aggregate_credits.cast}: one item per person, one role per TMDB role with its episode count (a
	 * character the actor already has is left out, {@link #distinct}).
	 */
	private static List<CastMember> seriesCast(TmdbAggregateCredits credits) {
		if (credits == null || credits.cast() == null) {
			return List.of();
		}
		List<CastMember> result = new ArrayList<>();
		Set<Integer> seen = new HashSet<>();
		for (TmdbAggregateCredits.Member m : credits.cast()) {
			if (m == null || m.id() == null || text(m.name()) == null || !seen.add(m.id())) {
				continue;
			}
			List<Role> roles = new ArrayList<>();
			for (TmdbAggregateCredits.Role r : m.roles() == null ? List.<TmdbAggregateCredits.Role>of() : m.roles()) {
				if (r != null) {
					roles.addAll(roles(r.character(), nonNegative(r.episodeCount())));
				}
			}
			if (!roles.isEmpty()) {
				result.add(new CastMember(m.id(), personName(m.name()), m.order(),
						profilePath(Stream.of(m.profilePath())), distinct(roles)));
			}
		}
		return sortByOrder(result);
	}

	/**
	 * The roles of one TMDB credit (or series role): one per character, split at {@code " / "}, in text order. Per
	 * part: every "(voice)" token is removed and makes the voice suggestion true; empty is no character. A role is
	 * identified by its actor and its character (review R60), so there is no role key.
	 */
	static List<Role> roles(String character, Integer episodeCount) {
		if (character == null || !character.contains(SPLIT)) {
			return List.of(role(character, episodeCount));
		}
		List<Role> roles = new ArrayList<>();
		for (String part : character.split(SPLIT, -1)) {
			roles.add(role(part, episodeCount));
		}
		return roles;
	}

	/**
	 * One role per character of an actor (review R60: actor and character identify a role, compared by
	 * {@link CharacterNames}): a character TMDB lists again for the same actor (two credits, or "Sara" and "Sara /
	 * Additional Voices") is left out, the first one with its voice suggestion and episode count stays.
	 */
	private static List<Role> distinct(List<Role> roles) {
		Set<String> seen = new HashSet<>();
		return roles.stream().filter(r -> seen.add(CharacterNames.key(r.character()))).toList();
	}

	private static Role role(String character, Integer episodeCount) {
		if (character == null) {
			return new Role(null, false, episodeCount);
		}
		boolean voice = VOICE.matcher(character).find();
		String cleaned = VOICE.matcher(character).replaceAll(" ").replaceAll("\\s+", " ").strip();
		if (cleaned.length() > 200) {
			cleaned = cleaned.substring(0, 200).strip(); // the entry_cast CHECK; TMDB's texts are far shorter
		}
		return new Role(cleaned.isEmpty() ? null : cleaned, voice, episodeCount);
	}

	/** Billing order ascending (none last), then name, then TMDB's own order (the sort is stable). */
	private static List<CastMember> sortByOrder(List<CastMember> members) {
		return members.stream()
			.sorted(Comparator.comparing(CastMember::order, Comparator.nullsLast(Comparator.naturalOrder()))
				.thenComparing(CastMember::name))
			.toList();
	}

	/** TMDB's profile path (decision D3): the first well-formed one, also for a person TMDB flags {@code adult}. */
	private static String profilePath(Stream<String> paths) {
		return paths.map(TmdbMapper::text).filter(PictureUrls::isTmdbProfilePath).findFirst()
			.orElse(null);
	}

	private static Integer nonNegative(Integer i) {
		return i == null || i < 0 ? null : i;
	}

	/** Step 21: a studio's or network's name, stripped, at most the label length ({@code studio_name_check}). */
	private static String labelName(String name) {
		String n = name.strip();
		return n.length() <= CompanyLabel.MAX_NAME ? n : n.substring(0, CompanyLabel.MAX_NAME).strip();
	}

	/** TMDB's name, stripped, at most the 300 characters the {@code person} CHECK allows. */
	private static String personName(String name) {
		String n = name.strip();
		return n.length() <= 300 ? n : n.substring(0, 300).strip();
	}

	public List<TmdbSearchHit> searchHits(EntryType type, TmdbSearchPage page) {
		if (page.results() == null) {
			return List.of();
		}
		return page.results().stream().filter(r -> r.id() != null).map(r -> type == EntryType.MOVIE
				? new TmdbSearchHit(r.id(), type, text(r.title()), text(r.originalTitle()), date(r.releaseDate()),
						text(r.overview()), text(r.posterPath()))
				: new TmdbSearchHit(r.id(), type, text(r.name()), text(r.originalName()), date(r.firstAirDate()),
						text(r.overview()), text(r.posterPath())))
			.filter(h -> h.title() != null)
			.toList();
	}

	/** TMDB's tv status → the airing status. Planned shows and pilots count as in production. */
	static SeriesStatus seriesStatus(String status) {
		if (status == null) {
			return null;
		}
		return switch (status.strip().toLowerCase(java.util.Locale.ROOT)) {
			case "returning series" -> SeriesStatus.RETURNING;
			case "ended" -> SeriesStatus.ENDED;
			case "canceled", "cancelled" -> SeriesStatus.CANCELED;
			case "in production", "planned", "pilot" -> SeriesStatus.IN_PRODUCTION;
			default -> null;
		};
	}

	/** TMDB flags the title adult or softcore (an absent flag counts as not flagged). */
	private static boolean flagged(Boolean adult, Boolean softcore) {
		return Boolean.TRUE.equals(adult) || Boolean.TRUE.equals(softcore);
	}

	private static List<GenreRef> genres(List<TmdbGenre> genres) {
		if (genres == null) {
			return List.of();
		}
		return genres.stream()
			.filter(g -> g.id() != null && text(g.name()) != null)
			.map(g -> new GenreRef(g.id(), g.name().strip()))
			.toList();
	}

	private static List<SeasonInfo> seasons(List<TmdbSeason> seasons) {
		if (seasons == null) {
			return null;
		}
		return seasons.stream()
			.filter(s -> s.seasonNumber() != null && s.seasonNumber() > 0)
			.filter(s -> s.episodeCount() != null && s.episodeCount() > 0)
			.map(s -> new SeasonInfo(s.seasonNumber(), s.episodeCount()))
			.sorted(Comparator.comparingInt(SeasonInfo::seasonNumber))
			.toList();
	}

	private static String text(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}

	private static Integer positive(Integer i) {
		return i == null || i <= 0 ? null : i;
	}

	private static LocalDate date(String s) {
		if (text(s) == null) {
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
