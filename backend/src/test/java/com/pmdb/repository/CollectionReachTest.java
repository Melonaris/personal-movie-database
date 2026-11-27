package com.pmdb.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.repository.CollectionRows.Reach;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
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
 * (the graphs here are DAGs) instead of walking the table's own way. Step 28.2 adds the service's writes, the top-level
 * invariant and the concurrent loop case.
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
