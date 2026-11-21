package com.pmdb.service;

import com.pmdb.model.SeasonInfo;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.CastMember;
import com.pmdb.model.TmdbValues.GenreRef;
import com.pmdb.model.TmdbValues.Role;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import com.pmdb.model.tmdb.TmdbAggregateCredits;
import com.pmdb.model.tmdb.TmdbCredits;
import com.pmdb.model.tmdb.TmdbGenre;
import com.pmdb.model.tmdb.TmdbMovie;
import com.pmdb.model.tmdb.TmdbSearchPage;
import com.pmdb.model.tmdb.TmdbSeason;
import com.pmdb.model.tmdb.TmdbSeries;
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
				flagged(m.adult(), m.softcore()), movieCast(m.credits()));
	}

	public TmdbValues series(TmdbSeries s) {
		return new TmdbValues(EntryType.SERIES, s.id(), text(s.name()), text(s.originalName()), date(s.firstAirDate()),
				text(s.overview()), text(s.posterPath()), null, seriesStatus(s.status()), genres(s.genres()),
				seasons(s.seasons()), flagged(s.adult(), s.softcore()), seriesCast(s.aggregateCredits()));
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Cast (step 13, plan.md → Feature 5 "Source: TMDB credits")
	// -----------------------------------------------------------------------------------------------------------------

	/** Every "(voice)" token, ignoring case and spaces inside the parentheses. */
	private static final Pattern VOICE = Pattern.compile("\\(\\s*voice\\s*\\)", Pattern.CASE_INSENSITIVE);

	/** Several characters in one text: "Austin Powers / Dr. Evil". */
	private static final String SPLIT = " / ";

	/** A TMDB profile path the {@code person} CHECK accepts. */
	private static final Pattern PROFILE_PATH = Pattern.compile("/\\S{1,199}");

	/** The longest role key the {@code entry_cast} CHECK accepts. */
	private static final int MAX_ROLE_KEY = 100;

	/**
	 * A movie's {@code credits.cast}: one item per credit. Credits of the same person (TMDB lists an actor with two
	 * characters as two credits) are grouped under one actor, whose order is the lowest of them; roles keep TMDB's order
	 * of the credits. No episode counts.
	 */
	private static List<CastMember> movieCast(TmdbCredits credits) {
		if (credits == null || credits.cast() == null) {
			return List.of();
		}
		Map<Integer, List<TmdbCredits.Credit>> byPerson = new LinkedHashMap<>();
		for (TmdbCredits.Credit c : credits.cast()) {
			if (c != null && c.id() != null && text(c.name()) != null && validKey(c.creditId())) {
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
				roles.addAll(roles(c.creditId(), c.character(), null));
			}
			boolean adult = sorted.stream().anyMatch(c -> Boolean.TRUE.equals(c.adult()));
			result.add(new CastMember(first.id(), personName(first.name()), first.order(),
					profilePath(adult, sorted.stream().map(TmdbCredits.Credit::profilePath)), roles));
		}
		return sortByOrder(result);
	}

	/** A series' {@code aggregate_credits.cast}: one item per person, one role per TMDB role with its episode count. */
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
				if (r != null && validKey(r.creditId())) {
					roles.addAll(roles(r.creditId(), r.character(), nonNegative(r.episodeCount())));
				}
			}
			if (!roles.isEmpty()) {
				result.add(new CastMember(m.id(), personName(m.name()), m.order(),
						profilePath(Boolean.TRUE.equals(m.adult()), Stream.of(m.profilePath())), roles));
			}
		}
		return sortByOrder(result);
	}

	/**
	 * The roles of one TMDB credit (or series role): one per character, split at {@code " / "}. The key of an unsplit
	 * one is the {@code credit_id}, the parts of a split one are {@code <credit_id>#1}, {@code #2}, ... in text order.
	 * Per part: every "(voice)" token is removed and makes the voice suggestion true; empty is no character.
	 */
	static List<Role> roles(String creditId, String character, Integer episodeCount) {
		String id = creditId.strip();
		if (character == null || !character.contains(SPLIT)) {
			return List.of(role(id, character, episodeCount));
		}
		String[] parts = character.split(SPLIT, -1);
		List<Role> roles = new ArrayList<>();
		for (int i = 0; i < parts.length; i++) {
			roles.add(role(id + "#" + (i + 1), parts[i], episodeCount));
		}
		return roles;
	}

	private static Role role(String key, String character, Integer episodeCount) {
		if (character == null) {
			return new Role(key, null, false, episodeCount);
		}
		boolean voice = VOICE.matcher(character).find();
		String cleaned = VOICE.matcher(character).replaceAll(" ").replaceAll("\\s+", " ").strip();
		if (cleaned.length() > 200) {
			cleaned = cleaned.substring(0, 200).strip(); // the entry_cast CHECK; TMDB's texts are far shorter
		}
		return new Role(key, cleaned.isEmpty() ? null : cleaned, voice, episodeCount);
	}

	/** Billing order ascending (none last), then name, then TMDB's own order (the sort is stable). */
	private static List<CastMember> sortByOrder(List<CastMember> members) {
		return members.stream()
			.sorted(Comparator.comparing(CastMember::order, Comparator.nullsLast(Comparator.naturalOrder()))
				.thenComparing(CastMember::name))
			.toList();
	}

	/** A credit id that gives keys the {@code entry_cast} CHECK accepts (with room for a {@code #n} suffix). */
	private static boolean validKey(String creditId) {
		return text(creditId) != null && creditId.strip().length() <= MAX_ROLE_KEY - 4;
	}

	/** TMDB's profile path (decision D3), but never for a person TMDB flags {@code adult}, and only a well-formed one. */
	private static String profilePath(boolean adult, Stream<String> paths) {
		if (adult) {
			return null;
		}
		return paths.map(TmdbMapper::text).filter(p -> p != null && PROFILE_PATH.matcher(p).matches()).findFirst()
			.orElse(null);
	}

	private static Integer nonNegative(Integer i) {
		return i == null || i < 0 ? null : i;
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
