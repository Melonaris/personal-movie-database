package com.pmdb.model;

import java.util.List;

/**
 * One collection of an import file (step 28, file version 9), as the import service takes it. {@code id} is only a
 * reference inside the file (the import always creates a new collection); {@code parents} name other collections of
 * the file by their id, {@code entries} the file's entries by theirs. {@code hidden} is already false for a normal
 * session. Anything else may be missing or null here; the import service checks it.
 */
public record ImportedCollection(String id, String name, String description, boolean hidden, List<String> parents,
		List<String> entries) {

	public ImportedCollection {
		parents = NullableLists.copyOrEmpty(parents);
		entries = NullableLists.copyOrEmpty(entries);
	}

}
