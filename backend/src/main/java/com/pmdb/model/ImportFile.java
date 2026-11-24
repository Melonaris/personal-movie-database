package com.pmdb.model;

import java.util.List;

/**
 * An import file as the import service takes it: its actors (version 2; none in version 1), its composers (version 3;
 * none before), its directors and creators (version 5; none before) and its entries.
 */
public record ImportFile(List<ImportedPerson> people, List<ImportedComposer> composers,
		List<ImportedFilmmaker> filmmakers, List<ImportedEntry> entries) {

	public ImportFile {
		people = people == null ? List.of() : List.copyOf(people);
		composers = composers == null ? List.of() : List.copyOf(composers);
		filmmakers = filmmakers == null ? List.of() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(filmmakers));
		entries = List.copyOf(entries);
	}

}
