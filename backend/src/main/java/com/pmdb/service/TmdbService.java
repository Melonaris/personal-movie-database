package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.SeasonInfo;
import com.pmdb.model.TmdbDiff;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.GenreRef;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.enums.EntryType;
import com.pmdb.repository.GenreRepository;
import com.pmdb.security.SessionContext;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * TMDB for the add flow and the comparison screen. TMDB never writes to an entry: everything here only reads, and
 * the user takes values over through the normal entry create or update.
 * <p>
 * Hidden genres: a TMDB genre whose local genre (matched by {@code tmdb_genre_id}) is hidden is left out for a normal
 * session, so the preview and the diff never show it.
 */
@Service
public class TmdbService {

	private final TmdbClient client;

	private final TmdbMapper mapper;

	private final GenreRepository genres;

	private final EntryService entries;

	public TmdbService(TmdbClient client, TmdbMapper mapper, GenreRepository genres, EntryService entries) {
		this.client = client;
		this.mapper = mapper;
		this.genres = genres;
		this.entries = entries;
	}

	/** TMDB search, first page. Needs a type and a non-blank query. The session only picks the mode's cache. */
	public List<TmdbSearchHit> search(SessionContext ctx, EntryType type, String query) {
		String q = query == null ? "" : query.strip();
		requireType(type);
		if (q.isEmpty()) {
			throw new FieldValidationException("query", "Search text is required");
		}
		return mapper.searchHits(type, client.search(ctx.fullAccess(), type, q));
	}

	/**
	 * The preview ("blueprint") of a new entry: TMDB's values mapped to the entry's fields, genres filtered for the
	 * session. Saves nothing. 404 if TMDB doesn't know the id.
	 */
	@Transactional(readOnly = true)
	public TmdbValues preview(SessionContext ctx, EntryType type, Integer tmdbId) {
		requireType(type);
		if (tmdbId == null || tmdbId < 1) {
			throw new FieldValidationException("tmdbId", "TMDB id is required");
		}
		return forSession(ctx, fetch(ctx, type, tmdbId));
	}

	/**
	 * The comparison screen ("refresh from TMDB") of an entry the session may see (404 otherwise): the fields where
	 * TMDB has a value that differs from the entry's, with both values. Fields TMDB doesn't provide are never listed
	 * (taking them over would only clear yours). Genres are compared as sets of names, seasons as a whole. Saves
	 * nothing; the user takes values over with a normal entry update.
	 */
	@Transactional(readOnly = true)
	public TmdbDiff diff(SessionContext ctx, UUID entryId) {
		EntryWithStates loaded = entries.get(ctx, entryId);
		Entry e = loaded.entry();
		if (e.getTmdbId() == null) {
			throw new FieldValidationException("tmdbId", "The entry has no TMDB id");
		}
		boolean series = e.getType() == EntryType.SERIES;
		TmdbValues current = new TmdbValues(e.getType(), e.getTmdbId(), e.getTitle(), e.getOriginalTitle(),
				e.getReleaseDate(), e.getDescription(), e.getPosterPath(), e.getRuntimeMinutes(), e.getSeriesStatus(),
				loaded.genres().stream().map(g -> new GenreRef(g.getTmdbGenreId(), g.getName())).toList(),
				series ? entries.seasons(ctx, entryId) : null);
		TmdbValues tmdb;
		try {
			tmdb = forSession(ctx, fetch(ctx, e.getType(), e.getTmdbId()));
		}
		catch (NotFoundException unknownToTmdb) {
			// the entry exists; it's its TMDB id that TMDB doesn't know
			throw new FieldValidationException("tmdbId", "TMDB has no " + e.getType() + " with this id");
		}

		List<String> differing = new ArrayList<>();
		differs(differing, "title", current.title(), tmdb.title());
		differs(differing, "originalTitle", current.originalTitle(), tmdb.originalTitle());
		differs(differing, "releaseDate", current.releaseDate(), tmdb.releaseDate());
		differs(differing, "description", current.description(), tmdb.description());
		differs(differing, "posterPath", current.posterPath(), tmdb.posterPath());
		if (series) {
			differs(differing, "seriesStatus", current.seriesStatus(), tmdb.seriesStatus());
		}
		else {
			differs(differing, "runtimeMinutes", current.runtimeMinutes(), tmdb.runtimeMinutes());
		}
		if (!tmdb.genres().isEmpty() && !nameSet(current).equals(nameSet(tmdb))) {
			differing.add("genre");
		}
		if (series && tmdb.seasons() != null && !tmdb.seasons().isEmpty()
				&& !sorted(current.seasons()).equals(sorted(tmdb.seasons()))) {
			differing.add("seasons");
		}
		return new TmdbDiff(entryId, e.getTmdbId(), List.copyOf(differing), only(current, differing),
				only(tmdb, differing));
	}

	private static void differs(List<String> differing, String key, Object current, Object tmdb) {
		if (tmdb != null && !Objects.equals(current, tmdb)) {
			differing.add(key);
		}
	}

	private static Set<String> nameSet(TmdbValues v) {
		return v.genres().stream().map(g -> g.name().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
	}

	private static List<SeasonInfo> sorted(List<SeasonInfo> seasons) {
		return seasons == null ? List.of()
				: seasons.stream().sorted(Comparator.comparingInt(SeasonInfo::seasonNumber)).toList();
	}

	/** Only the given keys' values; everything else null. */
	private static TmdbValues only(TmdbValues v, List<String> keys) {
		return new TmdbValues(v.type(), v.tmdbId(), keys.contains("title") ? v.title() : null,
				keys.contains("originalTitle") ? v.originalTitle() : null,
				keys.contains("releaseDate") ? v.releaseDate() : null,
				keys.contains("description") ? v.description() : null,
				keys.contains("posterPath") ? v.posterPath() : null,
				keys.contains("runtimeMinutes") ? v.runtimeMinutes() : null,
				keys.contains("seriesStatus") ? v.seriesStatus() : null, keys.contains("genre") ? v.genres() : null,
				keys.contains("seasons") ? sorted(v.seasons()) : null);
	}

	/** TMDB's current values for one movie or series, unfiltered (from the session's mode's cache). */
	TmdbValues fetch(SessionContext ctx, EntryType type, int tmdbId) {
		boolean full = ctx.fullAccess();
		return type == EntryType.MOVIE ? mapper.movie(client.movie(full, tmdbId))
				: mapper.series(client.series(full, tmdbId));
	}

	/** Leaves out the genres the session must not see (normal mode: the hidden ones). */
	TmdbValues forSession(SessionContext ctx, TmdbValues values) {
		Set<Integer> hidden = genres.tmdbGenreIdsHiddenFrom(ctx,
				values.genres().stream().map(GenreRef::tmdbGenreId).toList());
		if (hidden.isEmpty()) {
			return values;
		}
		return values.withGenres(values.genres().stream().filter(g -> !hidden.contains(g.tmdbGenreId())).toList());
	}

	private static void requireType(EntryType type) {
		if (type == null) {
			throw new FieldValidationException("type", "Type is required");
		}
	}

}
