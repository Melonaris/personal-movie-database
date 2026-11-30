package com.pmdb.model;

import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A create or update of an entry, as the services take it. Typed values plus two key sets:
 * <ul>
 * <li>{@code present}: the field keys the request mentioned (PATCH semantics: only those change). A present key with a
 * null value clears the field (MISSING); on create, an absent key is MISSING too.</li>
 * <li>{@code unknownFields}: the field keys to mark as deliberately unknown.</li>
 * </ul>
 * {@code tags} / {@code genres} are lists of names (field keys {@code tag} / {@code genre}). {@code tmdbGenreIds}
 * (null when absent) are TMDB genre ids of the entry's TMDB title, resolved to genres by {@code tmdb_genre_id}; either
 * of them present puts {@code genre} into {@code present}. {@code studios} / {@code networks} (step 21) are lists of
 * names like {@code genres} (field keys {@code studio} / {@code network}), {@code tmdbStudioIds} / {@code tmdbNetworkIds}
 * (null when absent) TMDB company / network ids of the entry's TMDB title, like {@code tmdbGenreIds}; either of a pair
 * present puts its field key into {@code present}. {@code composer} (step 15) is a composer name to link or create
 * (blank or null clears it) and {@code tmdbComposerId} a TMDB composer of the entry's TMDB title; either of them present
 * puts {@code composer} into {@code present}. {@code directors} / {@code creators} (step 20) are lists of names to link
 * or create, in order (null or empty clears the list), {@code tmdbDirectorIds} / {@code tmdbCreatorIds} (null when
 * absent) TMDB person ids of the entry's TMDB title's directors / creators; either of a pair present puts
 * {@code director} / {@code creator} into {@code present}. {@code trailer} (step 16) is a YouTube link or key as sent (the field
 * state service turns it into the key). {@code seasons} (series
 * only) replace the series' seasons when {@code present} contains {@code seasons}. {@code addCast} (step 13; null or
 * empty when absent; no field key, not in {@code present}) are roles picked from the TMDB cast of the entry's TMDB
 * title, never one the entry already has (same actor, same character). {@code removeCast} (review R60; empty when
 * absent; update only) are ids of the entry's roles to remove, the comparison screen's unticked attached roles; an id
 * that is no role of the entry the session may see changes nothing. {@code addTags} (step 34; empty when absent; no
 * field key, not in {@code present}) are tag names to add (the chosen TMDB keywords), linked by name like {@code tags}
 * after it, never replacing or removing a tag. {@code hidden} is null unless a full session set it; the services ignore it for normal
 * sessions anyway.
 */
public record EntryInput(EntryType type, EntryStatus status, String title, String originalTitle, LocalDate releaseDate,
		String description, String posterPath, Integer tmdbId, Integer runtimeMinutes, SeriesStatus seriesStatus,
		String trailer, String composer, Integer tmdbComposerId, List<String> directors,
		List<Integer> tmdbDirectorIds, List<String> creators, List<Integer> tmdbCreatorIds, List<String> tags,
		List<String> genres, List<Integer> tmdbGenreIds, List<String> studios, List<Integer> tmdbStudioIds,
		List<String> networks, List<Integer> tmdbNetworkIds,
		List<SeasonInfo> seasons,
		List<CastPick> addCast, List<UUID> removeCast, List<String> addTags, Set<String> unknownFields, Boolean hidden,
		Set<String> present) {

	/** The key {@code present} carries when the request contained {@code seasons} (no field key). */
	public static final String SEASONS = "seasons";

	public EntryInput {
		unknownFields = unknownFields == null ? Set.of() : Set.copyOf(unknownFields);
		present = present == null ? Set.of() : Set.copyOf(present);
		tmdbGenreIds = tmdbGenreIds == null ? null : List.copyOf(tmdbGenreIds);
		tmdbStudioIds = NullableLists.copy(tmdbStudioIds);
		tmdbNetworkIds = NullableLists.copy(tmdbNetworkIds);
		directors = NullableLists.copy(directors);
		creators = NullableLists.copy(creators);
		tmdbDirectorIds = NullableLists.copy(tmdbDirectorIds);
		tmdbCreatorIds = NullableLists.copy(tmdbCreatorIds);
		addCast = addCast == null ? List.of() : List.copyOf(addCast);
		removeCast = removeCast == null ? List.of() : List.copyOf(removeCast);
		addTags = addTags == null ? List.of() : List.copyOf(addTags);
	}

	/** Whether the request mentioned this field key (as a property or in {@code unknownFields}). */
	public boolean mentions(String key) {
		return present.contains(key) || unknownFields.contains(key);
	}

	/** Whether the request mentioned any field at all. */
	public boolean mentionsAnything() {
		return !present.isEmpty() || !unknownFields.isEmpty();
	}

}
