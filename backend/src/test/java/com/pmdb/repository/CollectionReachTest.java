package com.pmdb.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.CollectionEdit;
import com.pmdb.model.NewCollection;
import com.pmdb.model.SessionContext;
import com.pmdb.repository.CollectionRows.Reach;
import com.pmdb.service.CollectionService;
import com.pmdb.service.TrashService;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The derived reach table (step 28, plan.md → Feature 20, "Data model"): after {@link CollectionReachRepository#rebuild()}
 * {@code collection_reach} equals a recomputation in Java from the links, which enumerates every path (the graphs here
 * are DAGs) instead of walking the table's own way. Step 28.2 added the service's writes and the concurrent loop case;
 * 28.3a the invariants of the user's rules (hidden and normal collections kept apart, no empty collection).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class CollectionReachTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	TransactionTemplate tx;

	@Autowired
	CollectionReachRepository reach;

	@Autowired
	CollectionService service;

	@Autowired
	EntryRepository entries;

	@Autowired
	TrashService trash;

	CollectionRows rows;

	@BeforeEach
	void wipe() {
		rows = new CollectionRows(jdbc, tx, reach);
		rows.wipe();
	}

	@Test
	void everyCollectionReachesItself() {
		UUID alone = rows.collection("Alone", false);
		UUID secret = rows.collection("Secret", true);

		rows.rebuild();

		assertThat(rows.reachRows()).containsExactlyInAnyOrder(new Reach(alone, alone), new Reach(secret, secret));
		assertRecomputed();
	}

	@Test
	void aCollectionWithSeveralParentsIsReachedFromEach() {
		UUID marvel = rows.collection("Marvel", false);
		UUID favourites = rows.collection("Favourites", false);
		UUID phase = rows.collection("Phase One", false);
		UUID part = rows.collection("Part A", false);
		rows.link(marvel, phase);
		rows.link(favourites, phase);
		rows.link(phase, part);

		rows.rebuild();

		assertThat(rows.reachRows()).contains(new Reach(marvel, part), new Reach(favourites, part),
				new Reach(marvel, phase), new Reach(phase, phase))
			.doesNotContain(new Reach(marvel, favourites), new Reach(part, phase))
			.hasSize(3 + 3 + 2 + 1);
		assertRecomputed();
	}

	@Test
	void rebuildingFollowsEveryChangeOfLinksAndCollections() {
		UUID a = rows.collection("A", false);
		UUID m = rows.collection("M", false);
		UUID b = rows.collection("B", false);
		rows.link(a, m);
		rows.link(m, b);
		rows.rebuild();
		assertThat(rows.reachRows()).contains(new Reach(a, b));
		assertRecomputed();

		rows.unlink(m, b);
		rows.rebuild();
		assertThat(rows.reachRows()).doesNotContain(new Reach(a, b), new Reach(m, b));
		assertRecomputed();

		rows.link(a, b);
		rows.rebuild();
		assertThat(rows.reachRows()).contains(new Reach(a, b));
		assertRecomputed();

		jdbc.update("delete from collection where id = ?", a);
		assertThat(rows.reachRows()).noneMatch(r -> r.ancestor().equals(a) || r.descendant().equals(a));
		rows.rebuild();
		assertRecomputed();
	}

	@Test
	void randomGraphsEqualTheRecomputation() {
		Random random = new Random(28);
		for (int round = 0; round < 8; round++) {
			rows.wipe();
			int n = 6 + random.nextInt(10);
			List<UUID> ids = new ArrayList<>();
			List<Boolean> hidden = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				hidden.add(random.nextInt(4) == 0);
				ids.add(rows.collection("C" + i, hidden.get(i)));
			}
			// edges only from a lower to a higher index and between two of the same flag: a DAG, with several parents
			// and shared descendants
			for (int i = 0; i < n; i++) {
				for (int j = i + 1; j < n; j++) {
					if (hidden.get(i) == hidden.get(j) && random.nextInt(3) == 0) {
						rows.link(ids.get(i), ids.get(j));
					}
				}
			}
			rows.rebuild();
			assertRecomputed();
			// a second rebuild changes nothing
			Set<Reach> before = rows.reachRows();
			rows.rebuild();
			assertThat(rows.reachRows()).isEqualTo(before);
		}
	}

	/** The service never builds a loop, but should one exist, the rebuild still ends (UNION, not UNION ALL). */
	@Test
	void aLoopInTheTableStillEnds() {
		UUID a = rows.collection("A", false);
		UUID b = rows.collection("B", false);
		rows.link(a, b);
		rows.link(b, a);

		rows.rebuild();

		assertThat(rows.reachRows()).containsExactlyInAnyOrder(new Reach(a, a), new Reach(a, b),
				new Reach(b, a), new Reach(b, b));
	}

	@Test
	void rebuildRunsOnlyInTheCallersTransaction() {
		assertThatThrownBy(() -> reach.rebuild()).isInstanceOf(IllegalTransactionStateException.class);
		assertThatThrownBy(() -> reach.lock()).isInstanceOf(IllegalTransactionStateException.class);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Step 28.2: the service's writes
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Random sequences of every kind of write of {@link CollectionService} (create with parents, children and a first
	 * entry, child links in and out, parent edits, entries in and out, deletes, a forced hide), in both modes, refused
	 * ones included: after each, the reach table equals the recomputation, the graph has no loop, no link joins a hidden
	 * and a normal collection, no normal collection holds a hidden entry, and no collection is empty (the entries are
	 * never trashed here, so every collection reaches a live entry).
	 */
	@Test
	void afterEveryServiceWriteTheReachTableIsRecomputedAndTheRulesHold() {
		Random random = new Random(282);
		List<UUID> entryIds = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			entryIds.add(rows.entry("E" + i, i % 3 == 0, false));
		}
		List<UUID> ids = new ArrayList<>();
		int withLinks = 0;
		for (int step = 0; step < 160; step++) {
			SessionContext ctx = random.nextInt(3) == 0 ? SessionContext.NORMAL : SessionContext.FULL;
			try {
				switch (ids.size() < 3 ? 0 : random.nextInt(8)) {
					case 0 -> ids.add(service.create(ctx,
							new NewCollection("C" + step, null, pick(random, ids, 2), List.of(pick(random, entryIds)),
									pick(random, ids, 1), random.nextInt(3) == 0))
						.collection()
						.getId());
					case 1 -> service.addChild(ctx, pick(random, ids), pick(random, ids));
					case 2 -> service.removeChild(ctx, pick(random, ids), pick(random, ids));
					case 3 -> service.update(ctx, pick(random, ids),
							new CollectionEdit(false, null, false, null, pick(random, ids, 2)));
					case 4 -> service.addEntry(ctx, pick(random, ids), pick(random, entryIds));
					case 5 -> service.removeEntry(ctx, pick(random, ids), pick(random, entryIds));
					case 6 -> service.delete(ctx, pick(random, ids));
					default -> forceHidden(pick(random, entryIds));
				}
			}
			catch (FieldValidationException | NotFoundException refused) {
				// a loop, a mixed link, an id the session can't see, a member it can't use: nothing changed
			}
			ids.removeIf(id -> !rows.hiddenFlags().containsKey(id));
			assertRecomputed();
			assertNoLoop();
			assertKeptApart();
			assertNoEmptyCollection();
			withLinks += rows.links().isEmpty() ? 0 : 1;
		}
		assertThat(withLinks).as("steps that ended with some links").isGreaterThan(20);
	}

	/** Hides the entry the way a full-mode {@code PATCH ?forceHidden=true} does, unless it is hidden already. */
	private void forceHidden(UUID entry) {
		tx.executeWithoutResult(status -> {
			if (Boolean.FALSE.equals(jdbc.queryForObject("select hidden from entry where id = ?", Boolean.class, entry))) {
				service.beforeHiding(SessionContext.FULL, entries.findLive(SessionContext.FULL, entry).orElseThrow(), true);
				jdbc.update("update entry set hidden = true where id = ?", entry);
			}
		});
	}

	/** No link between a hidden and a normal collection, no hidden entry in a normal collection. */
	private void assertKeptApart() {
		assertThat(jdbc.queryForObject("select count(*) from collection_child l join collection p on p.id = l.parent_id"
				+ " join collection c on c.id = l.child_id where p.hidden <> c.hidden", Integer.class))
			.as("links between a hidden and a normal collection")
			.isZero();
		assertThat(jdbc.queryForObject("select count(*) from collection_entry m join collection c"
				+ " on c.id = m.collection_id join entry e on e.id = m.entry_id where not c.hidden and e.hidden",
				Integer.class))
			.as("hidden entries in normal collections")
			.isZero();
	}

	/** Every collection reaches a live entry (none is ever trashed in these tests). */
	private void assertNoEmptyCollection() {
		assertThat(jdbc.queryForObject("select count(*) from collection c where not exists (select 1"
				+ " from collection_reach r join collection_entry m on m.collection_id = r.descendant_id"
				+ " join entry e on e.id = m.entry_id where r.ancestor_id = c.id and e.deleted_at is null)",
				Integer.class))
			.as("empty collections")
			.isZero();
	}

	/**
	 * Two concurrent link requests that would together form a loop (A into B and B into A): the advisory lock makes them
	 * run one after the other, so the second sees the first's link and is refused.
	 */
	@Test
	void twoConcurrentLinksThatWouldTogetherFormALoopEndWithOneRefused() throws Exception {
		UUID entry = rows.entry("Shared", false, false);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			for (int round = 0; round < 5; round++) {
				UUID a = service.create(SessionContext.FULL, new NewCollection("A" + round, null, null, List.of(entry),
						null, null))
					.collection()
					.getId();
				UUID b = service.create(SessionContext.FULL, new NewCollection("B" + round, null, null, List.of(entry),
						null, null))
					.collection()
					.getId();
				CyclicBarrier start = new CyclicBarrier(2);
				Future<Boolean> aIntoB = pool.submit(() -> link(start, b, a));
				Future<Boolean> bIntoA = pool.submit(() -> link(start, a, b));
				assertThat(List.of(aIntoB.get(30, TimeUnit.SECONDS), bIntoA.get(30, TimeUnit.SECONDS)))
					.as("round " + round)
					.containsExactlyInAnyOrder(true, false);
				assertNoLoop();
				assertRecomputed();
			}
		}
		finally {
			pool.shutdownNow();
		}
	}

	/**
	 * Step 28.15 (review note 24): a restore from the trash takes the collections' lock before it reads the entry. A
	 * removal holds the lock while it finds the collection whose only entry is in the trash empty and deletes it: the
	 * restore waits, sees nothing of it until the removal commits, and then brings the entry back (without the deleted
	 * collection, as a removal that ran first would leave it). The reverse order is covered by the lock too: a removal
	 * that comes second waits for the restore's commit and then finds the entry live.
	 */
	@Test
	void aRestoreWaitsForARemovalThatHoldsTheCollectionsLock() throws Exception {
		UUID kept = rows.entry("Kept", false, true);
		UUID onlyOne = rows.collection("Only one", false);
		rows.member(onlyOne, kept);
		rows.rebuild();
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			CountDownLatch locked = new CountDownLatch(1);
			CountDownLatch release = new CountDownLatch(1);
			Future<Boolean> removal = pool.submit(() -> tx.execute(status -> {
				reach.lock();
				locked.countDown();
				await(release);
				// what the removal rule reads under the lock: the only entry is still in the trash
				boolean empty = Boolean.TRUE.equals(jdbc.queryForObject(
						"select deleted_at is not null from entry where id = ?", Boolean.class, kept));
				if (empty) {
					jdbc.update("delete from collection where id = ?", onlyOne);
				}
				return empty;
			}));
			assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
			Future<?> restore = pool.submit(() -> trash.restore(SessionContext.FULL, kept));
			Thread.sleep(500);
			assertThat(restore.isDone()).as("the restore waits for the lock").isFalse();
			assertThat(jdbc.queryForObject("select deleted_at is not null from entry where id = ?", Boolean.class, kept))
				.as("nothing restored yet")
				.isTrue();
			release.countDown();
			assertThat(removal.get(30, TimeUnit.SECONDS)).as("the removal saw the entry in the trash").isTrue();
			restore.get(30, TimeUnit.SECONDS);
			assertThat(jdbc.queryForObject("select deleted_at is null from entry where id = ?", Boolean.class, kept))
				.isTrue();
			assertThat(rows.hiddenFlags()).doesNotContainKey(onlyOne);
		}
		finally {
			pool.shutdownNow();
		}
	}

	private static void await(CountDownLatch latch) {
		try {
			assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	/** True when the link was made, false when it was refused as a loop. */
	private boolean link(CyclicBarrier start, UUID parent, UUID child) throws Exception {
		start.await(10, TimeUnit.SECONDS);
		try {
			service.addChild(SessionContext.FULL, parent, child);
			return true;
		}
		catch (FieldValidationException e) {
			assertThat(e.errors()).containsEntry("child", "would put the collection inside itself");
			return false;
		}
	}

	private static UUID pick(Random random, List<UUID> from) {
		return from.get(random.nextInt(from.size()));
	}

	/** Up to {@code max} distinct ids of {@code from}, or null (none) now and then. */
	private static List<UUID> pick(Random random, List<UUID> from, int max) {
		if (from.isEmpty() || random.nextInt(3) == 0) {
			return null;
		}
		List<UUID> picked = new ArrayList<>();
		for (int i = random.nextInt(max + 1); i > 0; i--) {
			picked.add(pick(random, from));
		}
		return picked;
	}

	/** No collection reaches itself through a link (the reach table is the recomputation, so its rows tell). */
	private void assertNoLoop() {
		Set<Reach> reached = rows.reachRows();
		rows.links().forEach((parent, children) -> children.forEach(child -> assertThat(reached)
			.as("a loop through %s → %s", parent, child)
			.doesNotContain(new Reach(child, parent))));
	}

	/** The reach table equals the recomputation from the links in the database. */
	private void assertRecomputed() {
		assertThat(rows.reachRows()).isEqualTo(recompute(rows.hiddenFlags().keySet(), rows.links()));
	}

	/**
	 * Every path of a DAG, followed depth first from every collection: (a, d) is reached when some path leads from a to
	 * d (the empty path for (a, a)).
	 */
	static Set<Reach> recompute(Set<UUID> collections, Map<UUID, List<UUID>> links) {
		Set<Reach> result = new HashSet<>();
		for (UUID start : collections) {
			Deque<UUID> ends = new ArrayDeque<>();
			ends.push(start);
			while (!ends.isEmpty()) {
				UUID end = ends.pop();
				result.add(new Reach(start, end));
				links.getOrDefault(end, List.of()).forEach(ends::push);
			}
		}
		return result;
	}

}
