package com.pmdb.model;

import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Network;
import com.pmdb.model.entity.Studio;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.field.FieldState;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An entry as the services return it: everything a response needs, already prepared for the session.
 *
 * @param entry the entity (read its column values only; its label sets may contain hidden labels)
 * @param tags the tags the session may see, sorted by name
 * @param genres the genres the session may see, sorted by name
 * @param studios the studios the session may see, sorted by name (step 21)
 * @param networks the series' networks the session may see, sorted by name (step 21; empty for a movie)
 * @param composer the composer's name (step 15), or null; read inside the transaction (the association is lazy)
 * @param directors the movie's directors' names in order (step 20; empty for a series or none), read inside the
 * transaction
 * @param creators the series' creators' names in order (step 20; empty for a movie or none)
 * @param computed the computed fields
 * @param fieldStates KNOWN / UNKNOWN / MISSING of every field of the session's mode that applies to the entry's type
 * @param score the entry ranking's score, certainty and likely range (step 23.5), computed against the ranked eligible
 * entries the session can see; null when the entry is unranked or not eligible (no watch history, trashed)
 * @param unranked eligible for the ranking with 0 rounds ("Unranked"); then {@code score} is null
 */
public record EntryWithStates(Entry entry, List<Tag> tags, List<Genre> genres, List<Studio> studios,
		List<Network> networks, String composer, List<String> directors, List<String> creators, ComputedValues computed,
		Map<String, FieldState> fieldStates, EntryScore score, boolean unranked) {

	public EntryWithStates {
		tags = List.copyOf(tags);
		genres = List.copyOf(genres);
		studios = List.copyOf(studios);
		networks = List.copyOf(networks);
		directors = List.copyOf(directors);
		creators = List.copyOf(creators);
		fieldStates = Collections.unmodifiableMap(new LinkedHashMap<>(fieldStates));
	}

}
