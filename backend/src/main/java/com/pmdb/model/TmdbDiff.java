package com.pmdb.model;

import com.pmdb.model.TmdbValues.CastMember;
import java.util.List;
import java.util.UUID;

/**
 * The comparison screen of one entry: the fields where TMDB has a value that differs from the entry's current value
 * ({@code differing}, field keys plus {@code seasons}, in field order), and both sides of exactly those fields
 * ({@code current} and {@code tmdb}; every other value is null). Season data is compared as a whole.
 * <p>
 * Step 13: {@code cast} is TMDB's cast for the session (the first 20 actors, hidden ones left out in normal mode), each
 * role with the ids of the entry's roles the session may see that are that TMDB role ({@code Role.attachedRoleIds},
 * review R60); the cast is never part of {@code differing}.
 */
public record TmdbDiff(UUID entryId, int tmdbId, List<String> differing, TmdbValues current, TmdbValues tmdb,
		List<CastMember> cast) {

	public TmdbDiff {
		cast = List.copyOf(cast);
	}

}
