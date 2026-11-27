package com.pmdb.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Hand-built collection graphs for the repository tests of step 28.1 (the service that keeps the rules comes in 28.2):
 * rows straight into the tables, the reach table rebuilt by {@link CollectionReachRepository#rebuild()} in a
 * transaction of its own.
 */
final class CollectionRows {

	/** The key of a reach row: (ancestor, descendant). */
	record Reach(UUID ancestor, UUID descendant) {
	}

	private final JdbcTemplate jdbc;

	private final TransactionTemplate tx;

	private final CollectionReachRepository reach;

	CollectionRows(JdbcTemplate jdbc, TransactionTemplate tx, CollectionReachRepository reach) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.reach = reach;
	}

	/** Removes every collection (links, members and reach rows go by the cascade) and every entry. */
	void wipe() {
		jdbc.update("delete from collection");
		jdbc.update("delete from entry");
	}

	UUID collection(String name, boolean hidden, boolean topLevel) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into collection (id, name, hidden, top_level) values (?, ?, ?, ?)", id, name, hidden,
				topLevel);
		return id;
	}

	void link(UUID parent, UUID child) {
		jdbc.update("insert into collection_child (parent_id, child_id) values (?, ?)", parent, child);
	}

	void unlink(UUID parent, UUID child) {
		jdbc.update("delete from collection_child where parent_id = ? and child_id = ?", parent, child);
	}

	void hide(UUID collection, boolean hidden) {
		jdbc.update("update collection set hidden = ? where id = ?", hidden, collection);
	}

	void member(UUID collection, UUID entry) {
		jdbc.update("insert into collection_entry (collection_id, entry_id) values (?, ?)", collection, entry);
	}

	UUID entry(String title, boolean hidden, boolean trashed) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, hidden, deleted_at) values (?, 'MOVIE', ?, ?, ?)", id, title,
				hidden, trashed ? Timestamp.from(Instant.now()) : null);
		return id;
	}

	void restore(UUID entry) {
		jdbc.update("update entry set deleted_at = null where id = ?", entry);
	}

	void rebuild() {
		tx.executeWithoutResult(status -> reach.rebuild());
	}

	/** The reach table as it is: pair → {@code visible_path}. */
	Map<Reach, Boolean> reachRows() {
		Map<Reach, Boolean> rows = new HashMap<>();
		jdbc.query("select ancestor_id, descendant_id, visible_path from collection_reach",
				rs -> {
					rows.put(new Reach(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), rs.getBoolean(3));
				});
		return rows;
	}

	/** The links as they are: parent → children. */
	Map<UUID, List<UUID>> links() {
		Map<UUID, List<UUID>> links = new HashMap<>();
		jdbc.query("select parent_id, child_id from collection_child", rs -> {
			links.computeIfAbsent(rs.getObject(1, UUID.class), k -> new java.util.ArrayList<>())
				.add(rs.getObject(2, UUID.class));
		});
		return links;
	}

	/** The collections as they are: id → hidden. */
	Map<UUID, Boolean> hiddenFlags() {
		Map<UUID, Boolean> flags = new HashMap<>();
		jdbc.query("select id, hidden from collection", rs -> {
			flags.put(rs.getObject(1, UUID.class), rs.getBoolean(2));
		});
		return flags;
	}

}
