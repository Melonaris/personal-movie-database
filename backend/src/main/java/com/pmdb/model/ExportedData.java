package com.pmdb.model;

import com.pmdb.model.entity.Composer;
import com.pmdb.model.entity.Person;
import java.util.List;

/**
 * Everything the export carries, already filtered for the session (file version 2, step 13): the actors (normal mode:
 * exactly those of the roles it can see; full mode: every actor) and the entries with their roles.
 */
public record ExportedData(List<Person> people, List<Composer> composers, List<ExportedEntry> entries) {

	public ExportedData {
		people = List.copyOf(people);
		composers = List.copyOf(composers);
		entries = List.copyOf(entries);
	}

}
