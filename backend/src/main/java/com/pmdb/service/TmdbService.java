package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.SessionContext;
import com.pmdb.model.TmdbDiff;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.GenreRef;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.enums.EntryType;
import com.pmdb.repository.GenreRepository;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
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

	/**
	 * TMDB search, first page. Needs a type and a non-blank query. The session picks the mode's cache and whether adult
	 * titles are included (full mode only, see {@link TmdbClient#search}).
	 */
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
	 * session. Saves nothing. 404 if TMDB doesn't know the id, and in normal mode also if TMDB flags it adult (see
	 * {@link TmdbClient#movie}). {@link TmdbValues#adultOrSoftcore()} is what the full-mode preview pre-ticks
	 * "hidden" from; the controller's mapper gives it to full sessions only.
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
		// the entry's own values: TMDB's content flags don't apply (and the diff never shows them)
		TmdbValues current = new TmdbValues(e.getType(), e.getTmdbId(), e.getTitle(), e.getOriginalTitle(),
				e.getReleaseDate(), e.getDescription(), e.getPosterPath(), e.getRuntimeMinutes(), e.getSeriesStatus(),
				loaded.genres().stream().map(g -> new GenreRef(g.getTmdbGenreId(), g.getName())).toList(),
				series ? entries.seasons(ctx, entryId) : null, false);
		TmdbValues tmdb;
		try {
			tmdb = forSession(ctx, fetch(ctx, e.getType(), e.getTmdbId()));
		}
		catch (NotFoundException unknownToTmdb) {
			// the entry exists; it's its TMDB id that TMDB doesn't know
			throw new FieldValidationException("tmdbId", "TMDB has no " + e.getType() + " with this id");
		}

		List<String> differing = FIELDS.stream()
			.filter(f -> f.appliesTo().includes(e.getType()) && f.differs(current, tmdb))
			.map(TmdbField::key)
			.toList();
		Set<String> keys = Set.copyOf(differing);
		return new TmdbDiff(entryId, e.getTmdbId(), differing, current.only(keys), tmdb.only(keys));
	}

	/** Which entry types a TMDB field applies to. */
	private enum AppliesTo {

		BOTH, MOVIE, SERIES;

		boolean includes(EntryType type) {
			return switch (this) {
				case BOTH -> true;
				case MOVIE -> type == EntryType.MOVIE;
				case SERIES -> type == EntryType.SERIES;
			};
		}

	}

	/**
	 * One field TMDB provides: its field key, its value in a {@link TmdbValues} (normalized for the comparison) and the
	 * entry types it applies to. It differs when TMDB has a value (not null, not an empty collection) that isn't the
	 * entry's.
	 */
	private record TmdbField(String key, Function<TmdbValues, Object> value, AppliesTo appliesTo) {

		boolean differs(TmdbValues current, TmdbValues tmdb) {
			Object theirs = value.apply(tmdb);
			boolean provided = theirs != null && !(theirs instanceof Collection<?> c && c.isEmpty());
			return provided && !Objects.equals(value.apply(current), theirs);
		}

	}

	/**
	 * Every field TMDB provides, in the order the diff lists them: the one place to add a TMDB field in this service
	 * ({@link TmdbValues#only} and the frontend's {@code utils/tmdb-values.ts} {@code TMDB_PROPERTY} follow it).
	 */
	private static final List<TmdbField> FIELDS = List.of(new TmdbField("title", TmdbValues::title, AppliesTo.BOTH),
			new TmdbField("originalTitle", TmdbValues::originalTitle, AppliesTo.BOTH),
			new TmdbField("releaseDate", TmdbValues::releaseDate, AppliesTo.BOTH),
			new TmdbField("description", TmdbValues::description, AppliesTo.BOTH),
			new TmdbField("posterPath", TmdbValues::posterPath, AppliesTo.BOTH),
			new TmdbField("runtimeMinutes", TmdbValues::runtimeMinutes, AppliesTo.MOVIE),
			new TmdbField("seriesStatus", TmdbValues::seriesStatus, AppliesTo.SERIES),
			// genres as sets of names ignoring case
			new TmdbField("genre", TmdbService::nameSet, AppliesTo.BOTH),
			// seasons as a whole, by season number
			new TmdbField("seasons", v -> TmdbValues.bySeasonNumber(v.seasons()), AppliesTo.SERIES));

	private static Set<String> nameSet(TmdbValues v) {
		return v.genres().stream().map(g -> g.name().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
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
