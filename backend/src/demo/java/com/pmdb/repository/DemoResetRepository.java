package com.pmdb.repository;

import com.pmdb.model.entity.Entry;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The demo's two native statements (demo build only; docs/architecture.md → "Demo build"): whether the library holds
 * anything at all, and wiping it. Unguarded on purpose (it is in {@code UNGUARDED_REPOSITORIES} through the demo test
 * supplement): it returns no row, and only the demo service calls it; the seed and the reset always run as a full
 * session, never for a request's mode.
 */
public interface DemoResetRepository extends Repository<Entry, UUID> {

	/** Whether any entry exists, live or trashed, hidden or not. */
	@Query(value = "select exists (select 1 from entry)", nativeQuery = true)
	boolean hasEntries();

	/**
	 * Empties every library table: entries with their seasons, watch events, watchthroughs, unknown markers, labels and
	 * roles, director and creator lists, studio and network links, the ranking rounds (step 23), the collections with their
	 * links, members and reach rows (step 28), the entries' shorts (step 30), the
	 * episode check's state and releases (step 35), the studios and networks, the actors, the composers, the filmmakers and the
	 * saved searches. Not {@code flyway_schema_history}, so the schema stays, and the session that
	 * asked keeps working.
	 */
	@Modifying
	@Query(value = """
			truncate table entry_cast, entry_tag, entry_genre, entry_unknown_field, watch_event, watchthrough, series_season,
			entry_director, entry_creator, entry_studio, entry_network, round_entry, collection_child, collection_entry,
			collection_reach, collection, entry_short, series_check,
			episode_release, entry, tag, genre, studio, network, person, composer, filmmaker, saved_search cascade
			""", nativeQuery = true)
	void wipeLibrary();

}
