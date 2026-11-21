package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.SessionContext;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.enums.EntryType;
import org.springframework.stereotype.Component;

/**
 * One TMDB movie or series for the session, mapped to {@link TmdbValues} and unfiltered (the callers filter what they
 * show): the one place that reads a TMDB title. The preview and the diff ({@link TmdbService}), the genre linking
 * ({@link LabelService}) and {@code addCast} ({@link CastService}) all go through here, so they share the same cached
 * details request (with its cast) in the session's mode, and its adult rule: in normal mode a title TMDB flags
 * {@code adult} doesn't exist ({@link TmdbClient#movie}).
 */
@Component
public class TmdbTitles {

	private final TmdbClient client;

	private final TmdbMapper mapper;

	public TmdbTitles(TmdbClient client, TmdbMapper mapper) {
		this.client = client;
		this.mapper = mapper;
	}

	/** TMDB's current values; {@link NotFoundException} for an id TMDB doesn't know (or an adult one in normal mode). */
	public TmdbValues fetch(SessionContext ctx, EntryType type, int tmdbId) {
		boolean full = ctx.fullAccess();
		return type == EntryType.MOVIE ? mapper.movie(client.movie(full, tmdbId))
				: mapper.series(client.series(full, tmdbId));
	}

	/**
	 * Like {@link #fetch}, for a value the client sent with an entry: an id TMDB doesn't know is the 400
	 * {@code tmdbId} "TMDB has no MOVIE with this id" (the entry exists or is being created; it's its TMDB id that TMDB
	 * doesn't know).
	 */
	public TmdbValues fetchForEntry(SessionContext ctx, EntryType type, int tmdbId) {
		try {
			return fetch(ctx, type, tmdbId);
		}
		catch (NotFoundException unknownToTmdb) {
			throw new FieldValidationException("tmdbId", "TMDB has no " + type + " with this id");
		}
	}

}
