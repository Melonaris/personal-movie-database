package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.security.AuthTestSupport;
import com.pmdb.service.ScoreCurve;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * The entry ranking's score in the entry responses and the search's {@code score} sort (step 23.5, plan.md → Feature 14
 * "Display", "Closest readings"). Ranked eligible entries carry {@code score}, {@code certainty} and
 * {@code scoreRange}, computed against the ranked eligible entries the session sees (so a strong hidden entry lowers
 * the scores in full mode only); unranked eligible entries carry {@code unranked: true}; entries without watch history
 * and trashed ones carry none of them. No rating, RD or round count in any response. The sort puts ranked eligible
 * entries in score order and every other entry last, in both directions.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class EntryScoreApiTest {

	static final String SECRET = "zzsecret";

	/** What no response may carry (spec 15.3), as property names anywhere in the JSON. */
	static final Set<String> NEVER = Set.of("rating", "rankRating", "rankRd", "rankRounds", "rd", "rounds",
			"scoreOrder", "watchStarted");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	EntryApi api;

	Cookie normal;

	Cookie full;

	/** Ranked visible entries, best first: four movies with a watch event and one series with a watchthrough. */
	List<UUID> ranked;

	/** Ratings of {@link #ranked}, in the same order. */
	static final double[] RATINGS = { 1900, 1700, 1500, 1300, 1100 };

	UUID unranked;

	/** Ranked once, but its watch log was removed: it keeps its values and is out of the ranking. */
	UUID left;

	/** Never watched. */
	UUID watchlist;

	UUID trashed;

	/** Hidden, ranked and stronger than everything: in full mode only. */
	UUID hidden;

	@BeforeEach
	void seed() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);
		ranked = new ArrayList<>();
		for (int i = 0; i < RATINGS.length; i++) {
			UUID id = i == 2 ? series("Ranked " + i) : watched("Ranked " + i, false);
			rank(id, RATINGS[i], 100, 6);
			ranked.add(id);
		}
		unranked = watched("Unranked", false);
		left = entry("Left", false, "MOVIE");
		rank(left, 2500, 200, 2);
		watchlist = entry("Watchlist", false, "MOVIE");
		trashed = watched("Trashed", false);
		rank(trashed, 2400, 100, 6);
		jdbc.update("update entry set deleted_at = now() where id = ?", trashed);
		hidden = watched(SECRET, true);
		rank(hidden, 2300, 100, 6);
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	private UUID entry(String title, boolean isHidden, String type) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, hidden) values (?, ?, ?, ?)", id, type, title, isHidden);
		return id;
	}

	private UUID watched(String title, boolean isHidden) {
		UUID id = entry(title, isHidden, "MOVIE");
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2000-01-01')", UUID.randomUUID(),
				id);
		return id;
	}

	private UUID series(String title) {
		UUID id = entry(title, false, "SERIES");
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'ABANDONED')", UUID.randomUUID(), id);
		return id;
	}

	private void rank(UUID id, double rating, double rd, int rounds) {
		jdbc.update("update entry set rank_rating = ?, rank_rd = ?, rank_rounds = ? where id = ?", rating, rd, rounds,
				id);
	}

	/**
	 * Spec section 8's percentile (the average win chance against the others) on the default score curve (median 6.0,
	 * spread 1.0; plan.md → Feature 14 "Score").
	 */
	private static double score(double rating, double... others) {
		double sum = 0;
		for (double other : others) {
			sum += 1 / (1 + Math.pow(10, -(rating - other) / 400));
		}
		return ScoreCurve.score(sum / others.length, 6.0, 1.0);
	}

	/** The ratings of the ranked visible entries other than number {@code i}, plus {@code extra}. */
	private static double[] othersThan(int i, double... extra) {
		List<Double> list = new ArrayList<>();
		for (int j = 0; j < RATINGS.length; j++) {
			if (j != i) {
				list.add(RATINGS[j]);
			}
		}
		for (double e : extra) {
			list.add(e);
		}
		return list.stream().mapToDouble(Double::doubleValue).toArray();
	}

	private MockHttpServletResponse search(Cookie session, String json) throws Exception {
		return api.send(session, HttpMethod.POST, "/api/entries/search", json);
	}

	private static Map<UUID, JsonNode> byId(JsonNode page) {
		Map<UUID, JsonNode> result = new HashMap<>();
		page.get("items").forEach(item -> result.put(UUID.fromString(item.get("id").asString()), item));
		return result;
	}

	private static List<String> titles(JsonNode page) {
		List<String> titles = new ArrayList<>();
		page.get("items").forEach(item -> titles.add(item.get("title").asString()));
		return titles;
	}

	private static void collectNames(JsonNode node, Set<String> names) {
		if (node.isObject()) {
			node.properties().forEach(p -> {
				names.add(p.getKey());
				collectNames(p.getValue(), names);
			});
		}
		else if (node.isArray()) {
			node.forEach(child -> collectNames(child, names));
		}
	}

	private static void assertScore(JsonNode entry, double expected, int certainty, double low, double high) {
		assertThat(entry.get("score").asDouble()).isCloseTo(expected, within(1e-9));
		assertThat(entry.get("certainty").asInt()).isEqualTo(certainty);
		assertThat(entry.get("scoreRange").get("low").asDouble()).isCloseTo(low, within(1e-9));
		assertThat(entry.get("scoreRange").get("high").asDouble()).isCloseTo(high, within(1e-9));
		assertThat(entry.has("unranked")).isFalse();
	}

	private static void assertNoScore(String what, JsonNode entry) {
		for (String property : List.of("score", "certainty", "scoreRange", "unranked")) {
			assertThat(entry.has(property)).as(what + " has no " + property).isFalse();
		}
	}

	@Test
	void theDetailCarriesTheScoreAgainstWhatTheSessionSees() throws Exception {
		JsonNode best = ok(api.entry(normal, ranked.get(0)));
		// the spec's example: 1900 against 1700 / 1500 / 1300 / 1100 → percentile 0.907 → 8.42 on the curve; RD 100 →
		// certainty 80 (references from Python's statistics.NormalDist)
		assertScore(best, score(1900, othersThan(0)), 80, score(1800, othersThan(0)), score(2000, othersThan(0)));
		assertThat(best.get("score").asDouble()).isCloseTo(8.419114594768608, within(1e-9));
		assertThat(best.get("scoreRange").get("low").asDouble()).isCloseTo(8.041254913051866, within(1e-9));
		assertThat(best.get("scoreRange").get("high").asDouble()).isCloseTo(8.729001733492154, within(1e-9));
		// full mode compares against the hidden entry too: a lower score for the same entry
		JsonNode bestFull = ok(api.entry(full, ranked.get(0)));
		assertScore(bestFull, score(1900, othersThan(0, 2300)), 80, score(1800, othersThan(0, 2300)),
				score(2000, othersThan(0, 2300)));
		assertThat(bestFull.get("score").asDouble()).isLessThan(best.get("score").asDouble());
		// the series (ranked through a watchthrough) is in the middle: the median, 6.0, in normal mode
		assertThat(ok(api.entry(normal, ranked.get(2))).get("score").asDouble()).isCloseTo(6.0, within(1e-9));

		JsonNode hiddenFull = ok(api.entry(full, hidden));
		assertScore(hiddenFull, score(2300, RATINGS), 80, score(2200, RATINGS), score(2400, RATINGS));
		assertThat(api.entry(normal, hidden).getStatus()).isEqualTo(404);

		for (Cookie session : List.of(normal, full)) {
			JsonNode u = ok(api.entry(session, unranked));
			assertThat(u.get("unranked").asBoolean()).isTrue();
			for (String property : List.of("score", "certainty", "scoreRange")) {
				assertThat(u.has(property)).as("unranked has no " + property).isFalse();
			}
			assertNoScore("left", ok(api.entry(session, left)));
			assertNoScore("watchlist", ok(api.entry(session, watchlist)));
		}
	}

	@Test
	void theListSearchAndTrashCarryTheSameScores() throws Exception {
		for (Cookie session : List.of(normal, full)) {
			JsonNode detail = ok(api.entry(session, ranked.get(1)));
			for (JsonNode page : List.of(ok(api.get(session, "/api/entries?size=200")),
					ok(search(session, "{\"size\":200}")))) {
				Map<UUID, JsonNode> items = byId(page);
				for (String property : List.of("score", "certainty", "scoreRange")) {
					assertThat(items.get(ranked.get(1)).get(property)).isEqualTo(detail.get(property));
				}
				assertThat(items.get(unranked).get("unranked").asBoolean()).isTrue();
				assertNoScore("left", items.get(left));
				assertNoScore("watchlist", items.get(watchlist));
				assertThat(items.containsKey(hidden)).isEqualTo(session == full);
			}
			JsonNode trash = ok(api.get(session, "/api/trash"));
			assertThat(trash.get("items")).hasSize(1);
			assertNoScore("trashed", trash.get("items").get(0));
		}
		// a page of the list scores each entry against all ranked entries the session sees, not only the page's
		JsonNode onePage = ok(search(normal, "{\"sort\":[{\"field\":\"score\",\"dir\":\"ASC\"}],\"size\":1}"));
		assertThat(onePage.get("items").get(0).get("score").asDouble()).isCloseTo(score(1100, othersThan(4)),
				within(1e-9));
	}

	@Test
	void noResponseCarriesARatingRdOrRoundCount() throws Exception {
		jdbc.update("insert into watchthrough (id, entry_id, status, started_on) values (?, ?, 'IN_PROGRESS', "
				+ "'2026-01-01')", UUID.randomUUID(), ranked.get(2));
		for (Cookie session : List.of(normal, full)) {
			Set<String> names = new TreeSet<>();
			for (String url : List.of("/api/entries/" + ranked.get(0), "/api/entries/" + unranked, "/api/entries",
					"/api/trash", "/api/continue-watching", "/api/tasks", "/api/ranking/status")) {
				collectNames(ok(api.get(session, url)), names);
			}
			collectNames(ok(search(session, "{\"sort\":[{\"field\":\"score\",\"dir\":\"DESC\"}]}")), names);
			assertThat(names).contains("score", "certainty", "scoreRange", "unranked").doesNotContainAnyElementsOf(NEVER);
		}
	}

	@Test
	void theScoreSortPutsRankedEntriesInScoreOrderAndEveryOtherEntryLast() throws Exception {
		JsonNode desc = ok(search(normal, "{\"sort\":[{\"field\":\"score\",\"dir\":\"DESC\"}]}"));
		// the rest by title: "Left" (ranked once, no watch history now), "Unranked", "Watchlist"
		assertThat(titles(desc)).containsExactly("Ranked 0", "Ranked 1", "Ranked 2", "Ranked 3", "Ranked 4", "Left",
				"Unranked", "Watchlist");
		List<Double> scores = new ArrayList<>();
		desc.get("items").forEach(item -> {
			if (item.has("score")) {
				scores.add(item.get("score").asDouble());
			}
		});
		assertThat(scores).hasSize(5).isSortedAccordingTo((a, b) -> Double.compare(b, a));
		JsonNode asc = ok(search(normal, "{\"sort\":[{\"field\":\"score\",\"dir\":\"ASC\"}]}"));
		assertThat(titles(asc)).containsExactly("Ranked 4", "Ranked 3", "Ranked 2", "Ranked 1", "Ranked 0", "Left",
				"Unranked", "Watchlist");
		assertThat(asc.get("total").asInt()).isEqualTo(8);

		// full mode sees the hidden entry, in its place
		JsonNode fullDesc = ok(search(full, "{\"sort\":[{\"field\":\"score\",\"dir\":\"DESC\"}]}"));
		assertThat(titles(fullDesc)).containsExactly(SECRET, "Ranked 0", "Ranked 1", "Ranked 2", "Ranked 3",
				"Ranked 4", "Left", "Unranked", "Watchlist");

		// a second order breaks the ties among the entries without a score
		JsonNode two = ok(search(normal,
				"{\"sort\":[{\"field\":\"score\",\"dir\":\"DESC\"},{\"field\":\"title\",\"dir\":\"DESC\"}]}"));
		assertThat(titles(two)).endsWith("Watchlist", "Unranked", "Left");

		// sortable, never filterable, and not a field
		MockHttpServletResponse condition = search(normal,
				"{\"filter\":{\"field\":\"score\",\"cmp\":\"GT\",\"value\":5}}");
		assertThat(condition.getStatus()).isEqualTo(400);
		assertThat(EntryApi.read(condition).get("errors").get("filter.field").asString())
			.isEqualTo("is not a known field");
		for (Cookie session : List.of(normal, full)) {
			List<String> keys = new ArrayList<>();
			ok(api.get(session, "/api/fields")).forEach(f -> keys.add(f.get("key").asString()));
			assertThat(keys).doesNotContain("score", "certainty", "scoreRange", "unranked");
		}
	}

}
