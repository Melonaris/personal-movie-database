package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.TmdbSearchHit;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.GenreRef;
import com.pmdb.model.enums.EntryType;
import com.pmdb.repository.GenreRepository;
import com.pmdb.security.SessionContext;
import java.util.List;
import java.util.Set;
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

	public TmdbService(TmdbClient client, TmdbMapper mapper, GenreRepository genres) {
		this.client = client;
		this.mapper = mapper;
		this.genres = genres;
	}

	/** TMDB search, first page. Needs a type and a non-blank query. */
	public List<TmdbSearchHit> search(EntryType type, String query) {
		String q = query == null ? "" : query.strip();
		requireType(type);
		if (q.isEmpty()) {
			throw new FieldValidationException("query", "Search text is required");
		}
		return mapper.searchHits(type, client.search(type, q));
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
		return forSession(ctx, fetch(type, tmdbId));
	}

	/** TMDB's current values for one movie or series, unfiltered. */
	TmdbValues fetch(EntryType type, int tmdbId) {
		return type == EntryType.MOVIE ? mapper.movie(client.movie(tmdbId)) : mapper.series(client.series(tmdbId));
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
