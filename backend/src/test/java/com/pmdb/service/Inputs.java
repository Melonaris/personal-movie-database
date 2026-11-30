package com.pmdb.service;

import com.pmdb.model.CastPick;
import com.pmdb.model.EntryInput;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Builds {@link EntryInput}s for service tests, in terms of field keys: {@code set("releaseDate", date).unknown("description")}. */
final class Inputs {

	private final Map<String, Object> values = new HashMap<>();

	private final Set<String> present = new LinkedHashSet<>();

	private final Set<String> unknown = new LinkedHashSet<>();

	private Boolean hidden;

	private final List<CastPick> addCast = new ArrayList<>();

	private final List<java.util.UUID> removeCast = new ArrayList<>();

	private final List<String> addTags = new ArrayList<>();

	static Inputs input() {
		return new Inputs();
	}

	/** A movie with every field that needs input answered. */
	static Inputs movie(String title) {
		return input().set("type", EntryType.MOVIE)
			.set("title", title)
			.set("status", EntryStatus.WATCHED)
			.unknown("originalTitle")
			.unknown("releaseDate")
			.unknown("description")
			.unknown("runtimeMinutes");
	}

	/** A series with every field that needs input answered. */
	static Inputs series(String title) {
		return input().set("type", EntryType.SERIES)
			.set("title", title)
			.set("status", EntryStatus.WANT_TO_WATCH)
			.unknown("originalTitle")
			.unknown("releaseDate")
			.unknown("description")
			.unknown("seriesStatus");
	}

	/** A present field with this value; null clears it. */
	Inputs set(String key, Object value) {
		values.put(key, value);
		present.add(key);
		return this;
	}

	Inputs unknown(String key) {
		unknown.add(key);
		return this;
	}

	Inputs hidden(Boolean value) {
		hidden = value;
		return this;
	}

	@SuppressWarnings("unchecked")
	EntryInput build() {
		return new EntryInput((EntryType) values.get("type"), (EntryStatus) values.get("status"),
				(String) values.get("title"), (String) values.get("originalTitle"),
				(LocalDate) values.get("releaseDate"), (String) values.get("description"),
				(String) values.get("posterPath"), (Integer) values.get("tmdbId"),
				(Integer) values.get("runtimeMinutes"), (SeriesStatus) values.get("seriesStatus"),
				(String) values.get("trailer"), (String) values.get("composer"), (Integer) values.get("tmdbComposerId"),
				(List<String>) values.get("director"), (List<Integer>) values.get("tmdbDirectorIds"),
				(List<String>) values.get("creator"), (List<Integer>) values.get("tmdbCreatorIds"),
				(List<String>) values.get("tag"), (List<String>) values.get("genre"),
				(List<Integer>) values.get("tmdbGenreIds"), (List<String>) values.get("studio"),
				(List<Integer>) values.get("tmdbStudioIds"), (List<String>) values.get("network"),
				(List<Integer>) values.get("tmdbNetworkIds"), null, addCast, removeCast, addTags, unknown, hidden,
				present);
	}

	/** Roles picked from the TMDB cast ({@code addCast}, step 13): no field key, not in {@code present}. */
	Inputs addCast(CastPick... picks) {
		addCast.addAll(List.of(picks));
		return this;
	}

	/** Roles to remove ({@code removeCast}, review R60): no field key, not in {@code present}. */
	Inputs removeCast(java.util.UUID... roleIds) {
		removeCast.addAll(List.of(roleIds));
		return this;
	}

	/** Tag names to add ({@code addTags}, step 34): no field key, not in {@code present}. */
	Inputs addTags(String... names) {
		addTags.addAll(List.of(names));
		return this;
	}

}
