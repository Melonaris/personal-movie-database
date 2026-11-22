package com.pmdb.model;

import java.util.List;

/**
 * An import file as the import service takes it: its actors (version 2; none in version 1), its composers (version 3;
 * none before) and its entries.
 */
public record ImportFile(List<ImportedPerson> people, List<ImportedComposer> composers, List<ImportedEntry> entries) {

	public ImportFile {
		people = people == null ? List.of() : List.copyOf(people);
		composers = composers == null ? List.of() : List.copyOf(composers);
		entries = List.copyOf(entries);
	}

}
