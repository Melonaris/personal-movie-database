package com.pmdb.model;

import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.Person;
import java.util.List;

/**
 * The person page (decision D1, step 13): an actor the session can see and every live entry the session can see with
 * a role of it, each with the actor's roles there (newest release first, entries without a date last, then title).
 */
public record PersonEntries(Person person, List<EntryRoles> entries) {

	public PersonEntries {
		entries = List.copyOf(entries);
	}

	/** One entry (in the session's shape) with the actor's roles on it. */
	public record EntryRoles(EntryWithStates entry, List<CastRole> roles) {

		public EntryRoles {
			roles = List.copyOf(roles);
		}

	}

}
