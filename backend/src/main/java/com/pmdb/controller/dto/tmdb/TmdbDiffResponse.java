package com.pmdb.controller.dto.tmdb;

import java.util.List;
import java.util.UUID;

/**
 * {@code GET /api/entries/{id}/tmdb-diff}: only the fields where TMDB has a value that differs from yours.
 * {@code differing} lists their keys (field keys, plus {@code seasons} for the season data as a whole);
 * {@code current} and {@code tmdb} carry both values of exactly those fields, with the entry's property names. A
 * current value that is absent is empty (see the entry's {@code fieldStates} for unknown or missing). Nothing is
 * ticked or taken over here: the client sends the chosen values as a normal {@code PATCH /api/entries/{id}}.
 * <p>
 * Step 13: {@code cast} is TMDB's cast (the first 20 actors, as in the preview); a role the entry already has (same
 * actor, same character, review R60) carries the ids of those roles ({@code attachedRoleIds}, only the roles the
 * session may see) and is shown ticked. Unticked ones are sent as {@code removeCast}, newly ticked ones as
 * {@code addCast}, in the same PATCH. The cast is never part of {@code differing}.
 * <p>
 * Step 34: {@code keywords} are TMDB's keywords the entry doesn't carry as a tag the session sees yet; the ticked ones
 * are sent as {@code addTags} in the same PATCH. Never part of {@code differing}.
 */
public record TmdbDiffResponse(UUID entryId, int tmdbId, List<String> differing, TmdbValuesResponse current,
		TmdbValuesResponse tmdb, List<TmdbCastMemberDto> cast, List<TmdbKeywordDto> keywords) {
}
