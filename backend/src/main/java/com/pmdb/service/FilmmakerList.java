package com.pmdb.service;

import com.pmdb.model.EntryInput;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Filmmaker;
import java.util.List;
import java.util.function.Function;

/**
 * Step 20: the one place that maps a REFERENCE_LIST field key ({@code director}, {@code creator}) to its request
 * properties, the entry's list, the input's values and TMDB's candidates. Used by {@link FilmmakerService} and
 * {@link FieldStateService}.
 */
enum FilmmakerList {

	DIRECTOR("director", "directors", "tmdbDirectorIds", "director", Entry::getDirectors, EntryInput::directors,
			EntryInput::tmdbDirectorIds, TmdbValues::directors),
	CREATOR("creator", "creators", "tmdbCreatorIds", "creator", Entry::getCreators, EntryInput::creators,
			EntryInput::tmdbCreatorIds, TmdbValues::creators);

	final String key;

	final String namesProperty;

	final String idsProperty;

	/** How TMDB's candidates are named in messages ("is not a director of this title on TMDB"). */
	final String noun;

	final Function<Entry, List<Filmmaker>> list;

	final Function<EntryInput, List<String>> names;

	final Function<EntryInput, List<Integer>> ids;

	final Function<TmdbValues, List<TmdbValues.FilmmakerRef>> candidates;

	FilmmakerList(String key, String namesProperty, String idsProperty, String noun,
			Function<Entry, List<Filmmaker>> list, Function<EntryInput, List<String>> names,
			Function<EntryInput, List<Integer>> ids,
			Function<TmdbValues, List<TmdbValues.FilmmakerRef>> candidates) {
		this.key = key;
		this.namesProperty = namesProperty;
		this.idsProperty = idsProperty;
		this.noun = noun;
		this.list = list;
		this.names = names;
		this.ids = ids;
		this.candidates = candidates;
	}

	static FilmmakerList of(String key) {
		return key.equals(DIRECTOR.key) ? DIRECTOR : CREATOR;
	}

}
