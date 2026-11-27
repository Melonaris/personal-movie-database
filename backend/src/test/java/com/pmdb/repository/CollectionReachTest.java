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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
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
 * {@code collection_reach} equals a recomputation in Java from the links and hidden flags, which enumerates every path
 * (the graphs here are DAGs) instead of walking the table's own way. Step 28.2 added the service's writes, the
 * top-level invariant and the concurrent loop case.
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

	CollectionRows rows;

	@BeforeEach
	void wipe() {
		rows = new CollectionRows(jdbc, tx, reach);
		rows.wipe();
	}

	@Test
	void everyCollectionReachesItselfVisiblyUnlessHidden() {
		UUID alone = rows.collection("Alone", false, true);
		UUID secret = rows.collection("Secret", true, true);

		rows.rebuild();

		assertThat(rows.reachRows()).containsExactlyInAnyOrderEntriesOf(
				Map.of(new Reach(alone, alone), true, new Reach(secret, secret), false));
		assertRecomputed();
	}

	@Test
	void aCollectionWithSeveralParentsIsReachedFromEach() {
		UUID marvel = rows.collection("Marvel", false, true);
		UUID favourites = rows.collection("Favourites", false, true);
		UUID phase = rows.collection("Phase One", false, false);
		UUID part = rows.collection("Part A", false, false);
		rows.link(marvel, phase);
		rows.link(favourites, phase);
		rows.link(phase, part);

		rows.rebuild();

		Map<Reach, Boolean> reached = rows.reachRows();
		assertThat(reached).containsEntry(new Reach(marvel, part), true)
			.containsEntry(new Reach(favourites, part), true)
			.containsEntry(new Reach(marvel, phase), true)
			.containsEntry(new Reach(phase, phase), true)
			.doesNotContainKey(new Reach(marvel, favourites))
			.doesNotContainKey(new Reach(part, phase))
			.hasSize(3 + 3 + 2 + 1);
		assertRecomputed();
	}

	@Test
	void aHiddenCollectionInTheMiddleMakesThePathInvisibleUnlessAnotherPathAvoidsIt() {
		UUID top = rows.collection("Top", false, true);
		UUID hidden = rows.collection("Hidden middle", true, false);
		UUID open = rows.collection("Open middle", false, false);
		UUID both = rows.collection("Reached both ways", false, false);
		UUID onlyHidden = rows.collection("Reached only through the hidden one", false, false);
		rows.link(top, hidden);
		rows.link(top, open);
		rows.link(hidden, both);
		rows.link(open, both);
		rows.link(hidden, onlyHidden);

		rows.rebuild();

		Map<Reach, Boolean> reached = rows.reachRows();
		assertThat(reached).containsEntry(new Reach(top, both), true)
			.containsEntry(new Reach(top, onlyHidden), false)
			.containsEntry(new Reach(top, hidden), false)
			.containsEntry(new Reach(hidden, hidden), false)
			.containsEntry(new Reach(hidden, both), false)
			.containsEntry(new Reach(onlyHidden, onlyHidden), true);
		assertRecomputed();
	}

	@Test
	void aHiddenEndMakesThePathInvisible() {
		UUID secret = rows.collection("Secret top", true, true);
		UUID child = rows.collection("Child", false, false);
		UUID hiddenLeaf = rows.collection("Hidden leaf", true, false);
		rows.link(secret, child);
		rows.link(child, hiddenLeaf);

		rows.rebuild();

		assertThat(rows.reachRows()).containsEntry(new Reach(secret, child), false)
			.containsEntry(new Reach(child, child), true)
			.containsEntry(new Reach(child, hiddenLeaf), false);
		assertRecomputed();
	}

	@Test
	void rebuildingFollowsEveryChangeOfLinksFlagsAndCollections() {
		UUID a = rows.collection("A", false, true);
		UUID h = rows.collection("H", true, false);
		UUID b = rows.collection("B", false, false);
		rows.link(a, h);
		rows.link(h, b);
		rows.rebuild();
		assertThat(rows.reachRows()).containsEntry(new Reach(a, b), false);

		rows.hide(h, false);
		rows.rebuild();
		assertThat(rows.reachRows()).containsEntry(new Reach(a, b), true).containsEntry(new Reach(h, h), true);
		assertRecomputed();

		rows.unlink(h, b);
		rows.rebuild();
		assertThat(rows.reachRows()).doesNotContainKey(new Reach(a, b)).doesNotContainKey(new Reach(h, b));
		assertRecomputed();

		rows.link(a, b);
		rows.hide(a, true);
		rows.rebuild();
		assertThat(rows.reachRows()).containsEntry(new Reach(a, b), false);
		assertRecomputed();

		jdbc.update("delete from collection where id = ?", a);
		assertThat(rows.reachRows().keySet()).noneMatch(r -> r.ancestor().equals(a) || r.descendant().equals(a));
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
			for (int i = 0; i < n; i++) {
				ids.add(rows.collection("C" + i, random.nextInt(4) == 0, false));
			}
			// edges only from a lower to a higher index: a DAG, with several parents and shared descendants
			for (int i = 0; i < n; i++) {
				for (int j = i + 1; j < n; j++) {
					if (random.nextInt(4) == 0) {
						rows.link(ids.get(i), ids.get(j));
					}
				}
			}
			rows.rebuild();
			assertRecomputed();
			// a second rebuild changes nothing
			Map<Reach, Boolean> before = rows.reachRows();
			rows.rebuild();
			assertThat(rows.reachRows()).isEqualTo(before);
		}
	}

	/** The service never builds a loop, but should one exist, the rebuild still ends (UNION, not UNION ALL). */
	@Test
	void aLoopInTheTableStillEnds() {
		UUID a = rows.collection("A", false, true);
		UUID b = rows.collection("B", false, false);
		rows.link(a, b);
		rows.link(b, a);

		rows.rebuild();

		assertThat(rows.reachRows().keySet()).containsExactlyInAnyOrder(new Reach(a, a), new Reach(a, b),
				new Reach(b, a), new Reach(b, b));
	}

	@Test
	void rebuildRunsOnlyInTheCallersTransaction() {
		assertThatThrownBy(() -> reach.rebuild()).isInstanceOf(IllegalTransactionStateException.class);
		assertThatThrownBy(() -> reach.lock()).isInstanceOf(IllegalTransactionStateException.class);
		assertThatThrownBy(() -> reach.markParentlessTopLevel()).isInstanceOf(IllegalTransactionStateException.class);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Step 28.2: the service's writes
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Random sequences of every kind of write of {@link CollectionService} (create with parents and children, child
	 * links in and out, parent edits, hiding), in both modes, refused ones included: after each, the reach table equals
	 * the recomputation, no collection without parents is below the top level, and the graph has no loop.
	 */
	@Test
	void afterEveryServiceWriteTheReachTableIsRecomputedAndTheTopLevelInvariantHolds() {
		Random random = new Random(282);
		List<UUID> entries = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			entries.add(rows.entry("E" + i, i % 3 == 0, false));
		}
		List<UUID> ids = new ArrayList<>();
		for (int step = 0; step < 120; step++) {
			SessionContext ctx = random.nextInt(3) == 0 ? SessionContext.NORMAL : SessionContext.FULL;
			try {
				switch (ids.size() < 3 ? 0 : random.nextInt(5)) {
					case 0 -> ids.add(service.create(ctx,
							new NewCollection("C" + step, null, pick(random, ids, 2), List.of(pick(random, entries)),
									pick(random, ids, 1), random.nextInt(4) == 0))
						.collection()
						.getId());
					case 1 -> service.addChild(ctx, pick(random, ids), pick(random, ids));
					case 2 -> service.removeChild(ctx, pick(random, ids), pick(random, ids));
					case 3 -> service.update(ctx, pick(random, ids),
							new CollectionEdit(false, null, false, null, pick(random, ids, 2), null));
					default -> service.update(ctx, pick(random, ids),
							new CollectionEdit(false, null, false, null, null, random.nextBoolean()));
				}
			}
			catch (FieldValidationException | NotFoundException refused) {
				// a loop, an id the session can't see, a member it can't use: nothing changed
			}
			ids.removeIf(id -> !rows.hiddenFlags().containsKey(id));
			assertRecomputed();
			assertTopLevelInvariant();
			assertNoLoop();
		}
		assertThat(rows.links()).as("the sequence built some links").isNotEmpty();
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

	/** A collection without any parent link is always top level (plan.md → Feature 20, "Top level"). */
	private void assertTopLevelInvariant() {
		assertThat(jdbc.queryForObject("select count(*) from collection c where not c.top_level and not exists"
				+ " (select 1 from collection_child l where l.child_id = c.id)", Integer.class))
			.as("collections without parents below the top level")
			.isZero();
	}

	/** No collection reaches itself through a link (the reach table is the recomputation, so its rows tell). */
	private void assertNoLoop() {
		Map<Reach, Boolean> reached = rows.reachRows();
		rows.links().forEach((parent, children) -> children.forEach(child -> assertThat(reached)
			.as("a loop through %s → %s", parent, child)
			.doesNotContainKey(new Reach(child, parent))));
	}

	/** The reach table equals the recomputation from the links and flags in the database. */
	private void assertRecomputed() {
		assertThat(rows.reachRows()).isEqualTo(recompute(rows.hiddenFlags(), rows.links()));
	}

	/**
	 * Every path of a DAG, enumerated depth first from every collection: (a, d) is reached when some path leads from a to
	 * d (the empty path for (a, a)), and visible when some such path has no hidden collection on it, ends included.
	 */
	static Map<Reach, Boolean> recompute(Map<UUID, Boolean> hidden, Map<UUID, List<UUID>> links) {
		Map<Reach, Boolean> result = new HashMap<>();
		for (UUID start : hidden.keySet()) {
			Deque<List<UUID>> paths = new ArrayDeque<>();
			paths.push(List.of(start));
			while (!paths.isEmpty()) {
				List<UUID> path = paths.pop();
				UUID end = path.getLast();
				boolean visible = path.stream().noneMatch(hidden::get);
				result.merge(new Reach(start, end), visible, Boolean::logicalOr);
				for (UUID child : links.getOrDefault(end, List.of())) {
					List<UUID> longer = new ArrayList<>(path);
					longer.add(child);
					paths.push(longer);
				}
			}
		}
		return result;
	}

}
