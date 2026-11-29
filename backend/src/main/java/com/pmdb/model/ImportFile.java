package com.pmdb.model;

import java.util.List;

/**
 * An import file as the import service takes it: its actors (version 2; none in version 1), its composers (version 3;
 * none before), its directors and creators (version 5; none before), its entries and (version 7, step 23.6) its ranking
 * rounds (none before; 2 to 5 places each since version 11, step 32), and (version 9, step 28) its collections (none
 * before).
 */
public record ImportFile(List<ImportedPerson> people, List<ImportedComposer> composers,
		List<ImportedFilmmaker> filmmakers, List<ImportedEntry> entries, List<ImportedRound> rounds,
		List<ImportedCollection> collections) {

	public ImportFile {
		people = people == null ? List.of() : List.copyOf(people);
		composers = composers == null ? List.of() : List.copyOf(composers);
		filmmakers = NullableLists.copyOrEmpty(filmmakers);
		entries = List.copyOf(entries);
		rounds = NullableLists.copyOrEmpty(rounds);
		collections = NullableLists.copyOrEmpty(collections);
	}

}
