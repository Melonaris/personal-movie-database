package com.pmdb.repository;

import com.pmdb.model.PersonBrowseQuery;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Person;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;

/**
 * The Actors page's aggregates (step 22, plan.md → Feature 13; a Spring Data fragment of {@link PersonRepository},
 * implemented with the Criteria API in {@link PersonAggregatesImpl}): Specifications can't group. Filtered with
 * {@code VisibilitySpecs.ownerVisibleTo} and {@code linkedPersonVisibleTo} like the role queries
 * ({@code castVisibleTo}), so normal mode never lists, counts or names anything only hidden or trashed entries have.
 */
public interface PersonAggregates {

	/**
	 * One actor with its count of live entries the session can see, and (only meaningful in full mode) whether one of
	 * them is hidden.
	 */
	record Counted(Person person, long entryCount, boolean hasHiddenEntries) {
	}

	/** One live entry the session can see with a role of the actor {@code personId}. */
	record EntryOfPerson(UUID personId, UUID entryId, String title, LocalDate releaseDate) {
	}

	/**
	 * One page of the actors with a role on a live entry the session can see (normal mode: a role
	 * {@code castVisibleTo} the session, so exactly the actors {@code personVisibleTo} admits; full mode: every actor
	 * with a role on a live entry), each with its entry count, in the query's order, with the total of the same
	 * actors. The full-mode {@code hidden} filter of the query is applied only for a full session.
	 */
	Page<Counted> browse(SessionContext ctx, PersonBrowseQuery query);

	/** The live entries the session can see with a role of each given actor (a role {@code castVisibleTo} it). */
	List<EntryOfPerson> liveEntriesOf(SessionContext ctx, Collection<UUID> personIds);

}
