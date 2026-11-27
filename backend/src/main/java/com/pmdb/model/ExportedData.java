package com.pmdb.model;

import com.pmdb.model.entity.Composer;
import com.pmdb.model.entity.Filmmaker;
import com.pmdb.model.entity.Person;
import java.util.List;

/**
 * Everything the export carries, already filtered for the session (file version 2, step 13): the actors (normal mode:
 * exactly those of the roles it can see; full mode: every actor), the composers and (step 20) the directors and
 * creators (normal mode: those of the exported entries; full mode: all), and the entries with their roles. Step 23.6
 * (file version 7): the whole rounds whose 5 entries are exported, oldest first. Step 28 (file version 9): the
 * collections that exist for the session, by name ignoring case, then id.
 */
public record ExportedData(List<Person> people, List<Composer> composers, List<Filmmaker> filmmakers,
		List<ExportedEntry> entries, List<ExportedRound> rounds, List<ExportedCollection> collections) {

	public ExportedData {
		people = List.copyOf(people);
		composers = List.copyOf(composers);
		filmmakers = List.copyOf(filmmakers);
		entries = List.copyOf(entries);
		rounds = List.copyOf(rounds);
		collections = List.copyOf(collections);
	}

}
