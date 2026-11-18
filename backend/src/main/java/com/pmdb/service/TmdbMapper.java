package com.pmdb.service;

import com.pmdb.model.SeasonInfo;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.GenreRef;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import com.pmdb.model.tmdb.TmdbGenre;
import com.pmdb.model.tmdb.TmdbMovie;
import com.pmdb.model.tmdb.TmdbSearchPage;
import com.pmdb.model.tmdb.TmdbSeason;
import com.pmdb.model.tmdb.TmdbSeries;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Turns TMDB responses into the entry's field values ({@link TmdbValues}):
 * <ul>
 * <li>both types: title, original title, release / first-air date, description (TMDB's overview), poster path,
 * genres</li>
 * <li>movies: runtime</li>
 * <li>series: seasons with their episode counts and the airing status</li>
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
				flagged(m.adult(), m.softcore()));
	}

	public TmdbValues series(TmdbSeries s) {
		return new TmdbValues(EntryType.SERIES, s.id(), text(s.name()), text(s.originalName()), date(s.firstAirDate()),
				text(s.overview()), text(s.posterPath()), null, seriesStatus(s.status()), genres(s.genres()),
				seasons(s.seasons()), flagged(s.adult(), s.softcore()));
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
