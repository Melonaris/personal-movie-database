package com.pmdb.model;

import java.util.List;

/** An import file as the import service takes it: its actors (version 2; none in version 1) and its entries. */
public record ImportFile(List<ImportedPerson> people, List<ImportedEntry> entries) {

	public ImportFile {
		people = people == null ? List.of() : List.copyOf(people);
		entries = List.copyOf(entries);
	}

}
