package com.pmdb.model;

import com.pmdb.model.entity.Person;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One actor of the Actors page (step 22, plan.md → Feature 13).
 *
 * @param person the actor (the session can see it)
 * @param entryCount the live entries the session can see with a role of the actor (several roles on one entry count
 * once)
 * @param latest the newest of those entries (the one the person page lists first), null when there is none
 * @param hasHiddenEntries full mode only: the actor has a role on a live hidden entry; always false for a normal
 * session
 */
public record BrowsedPerson(Person person, long entryCount, Latest latest, boolean hasHiddenEntries) {

	/** The newest entry of an actor: what the row's "Latest: <title> (<year>)" line shows. */
	public record Latest(UUID id, String title, LocalDate releaseDate) {
	}

}
