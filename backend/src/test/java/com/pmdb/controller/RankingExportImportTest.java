package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.data.Offset;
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
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Step 23.6 (plan.md → Feature 14 "Export, import and demo"): the export file version 7 carries the ranking rounds
 * (whole rounds of exported entries only, normal mode none with a hidden entry), the import stores them and replays
 * them in {@code submittedAt} order so the ratings follow from the rounds, a round naming an entry that isn't in the
 * file is a 400 keyed by position, a round naming a skipped entry is left out whole, and older files import unranked.
 * Step 30 (file version 10): a round a permanent delete shortened (2 to 4 entries) is exported only in full mode, with
 * its places in competition numbering (also a legacy round's gaps), never one below 2 rows; the import takes 2 to 5
 * places in both modes, and a round trip with short rounds gives the same ratings.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class RankingExportImportTest {

	static final String SECRET = "zzsecret";

	/** The ratings after a replay equal the original ones (the same math in the same order); rounding only. */
	static final Offset<Double> TOLERANCE = Offset.offset(1e-9);

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	EntryApi api;

	Cookie normal;

	Cookie full;

	@BeforeEach
	void setUp() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);
	}

	@AfterEach
	void tearDown() {
		TestData.wipe(jdbc);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Helpers
	// -----------------------------------------------------------------------------------------------------------------

	/** A movie with one watch event (eligible), created by {@code session}; {@code hidden} only counts in full mode. */
	private UUID watchedMovie(Cookie session, String title, boolean hidden) throws Exception {
		UUID id = api.createId(session, hidden ? movie(title).with("hidden", true) : movie(title));
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2000-01-01')", UUID.randomUUID(),
				id);
		return id;
	}

	private void round(UUID roundId, Instant at, Map<UUID, Integer> places) {
		places.forEach((entry, place) -> jdbc.update(
				"insert into round_entry (round_id, entry_id, place, submitted_at) values (?, ?, ?, ?)", roundId, entry,
				place, Timestamp.from(at)));
	}

	private static Map<UUID, Integer> places(List<UUID> entries, int... places) {
		Map<UUID, Integer> result = new java.util.LinkedHashMap<>();
		for (int i = 0; i < entries.size(); i++) {
			result.put(entries.get(i), places[i]);
		}
		return result;
	}

	private JsonNode export(Cookie session) throws Exception {
		return EntryApi.ok(api.get(session, "/api/export"));
	}

	private MockHttpServletResponse post(Cookie session, String url, JsonNode file) throws Exception {
		return api.send(session, HttpMethod.POST, url, file.toString());
	}

	/**
	 * {@code rounds} rounds in {@code session}, each picked by the server and ordered by the entries' title rank in
	 * {@code quality} (best first); every third round has a tie on places 2 and 3.
	 */
	private void rank(Cookie session, List<String> quality, int rounds) throws Exception {
		for (int r = 0; r < rounds; r++) {
			JsonNode round = EntryApi.ok(api.get(session, "/api/ranking/round"));
			List<JsonNode> entries = new ArrayList<>();
			round.get("entries").forEach(entries::add);
			entries.sort(Comparator.comparingInt(e -> quality.indexOf(e.get("title").asString())));
			StringBuilder json = new StringBuilder("{\"token\":\"" + round.get("token").asString() + "\",\"places\":[");
			for (int i = 0; i < entries.size(); i++) {
				int place = r % 3 == 2 && i == 2 ? 2 : i + 1;
				json.append(i == 0 ? "" : ",").append("{\"entry\":\"").append(entries.get(i).get("id").asString())
					.append("\",\"place\":").append(place).append('}');
			}
			MockHttpServletResponse stored = api.send(session, HttpMethod.POST, "/api/ranking/rounds",
					json.append("]}").toString());
			assertThat(stored.getStatus()).as(stored.getContentAsString()).isEqualTo(204);
		}
	}

	/** title → {rating, rd, rounds} of every entry. */
	private Map<String, double[]> ratings() {
		Map<String, double[]> result = new HashMap<>();
		jdbc.query("select title, rank_rating, rank_rd, rank_rounds from entry", rs -> {
			result.put(rs.getString(1), new double[] { rs.getDouble(2), rs.getDouble(3), rs.getInt(4) });
		});
		return result;
	}

	private static void assertSameRatings(Map<String, double[]> actual, Map<String, double[]> expected) {
		assertThat(actual.keySet()).containsExactlyInAnyOrderElementsOf(expected.keySet());
		expected.forEach((title, values) -> {
			assertThat(actual.get(title)[0]).as(title + " rating").isCloseTo(values[0], TOLERANCE);
			assertThat(actual.get(title)[1]).as(title + " rd").isCloseTo(values[1], TOLERANCE);
			assertThat(actual.get(title)[2]).as(title + " rounds").isEqualTo(values[2]);
		});
	}

	private static List<String> places(JsonNode round, Map<String, String> titleById) {
		List<String> result = new ArrayList<>();
		round.get("places")
			.forEach(p -> result.add(titleById.get(p.get("entry").asString()) + ":" + p.get("place").asInt()));
		return result;
	}

	private static Map<String, String> titleById(JsonNode export) {
		Map<String, String> result = new HashMap<>();
		export.get("entries").forEach(e -> result.put(e.get("id").asString(), e.get("title").asString()));
		return result;
	}

	private static JsonNode file(String entries, String rounds) throws Exception {
		return JSON.readTree("{\"version\":7,\"entries\":[" + entries + "],\"rounds\":[" + rounds + "]}");
	}

	/** Six watched movies with the file ids e0 to e5 (titles M0 to M5). */
	private static String sixMovies() {
		List<String> entries = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			entries.add("{\"id\":\"e" + i + "\",\"type\":\"MOVIE\",\"status\":\"WATCHED\",\"title\":\"M" + i
					+ "\",\"watchEvents\":[{\"watchedOn\":\"2000-01-01\"}]}");
		}
		return String.join(",", entries);
	}

	private static String fileRound(String id, String at, String... entryPlace) {
		StringBuilder json = new StringBuilder("{\"id\":\"" + id + "\",\"submittedAt\":\"" + at + "\",\"places\":[");
		for (int i = 0; i < entryPlace.length; i++) {
			String[] parts = entryPlace[i].split(":");
			json.append(i == 0 ? "" : ",").append("{\"entry\":\"").append(parts[0]).append("\",\"place\":")
				.append(parts[1]).append('}');
		}
		return json.append("]}").toString();
	}

	private int count(String sql) {
		return jdbc.queryForObject(sql, Integer.class);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Export
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Plan: "Normal mode exports only rounds whose 5 entries it exports (rounds stay whole, spec 15.5). Full mode exports
	 * all of them": every round whose entries are all in the file. A round with a trashed entry is in neither export
	 * (its entries can't all be named). Step 30: a round that lost a permanently deleted entry keeps 4 rows (the
	 * rebuild renumbers them); full mode exports it, normal mode only rounds of 5.
	 */
	@Test
	void theExportCarriesWholeRoundsOfExportedEntriesOnlyOldestFirst() throws Exception {
		List<UUID> visible = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			visible.add(watchedMovie(full, "V" + i, false));
		}
		UUID hidden = watchedMovie(full, SECRET + " movie", true);
		UUID trashed = watchedMovie(full, "Trashed", false);
		UUID deleted = watchedMovie(full, "Deleted", false);
		Instant t = Instant.parse("2026-11-01T10:00:00Z");
		UUID visibleRound = UUID.randomUUID();
		UUID earlierRound = UUID.randomUUID();
		UUID hiddenRound = UUID.randomUUID();
		UUID trashedRound = UUID.randomUUID();
		UUID deletedRound = UUID.randomUUID();
		round(visibleRound, t.plusSeconds(60), places(visible.subList(0, 5), 1, 2, 2, 4, 5));
		round(earlierRound, t, places(visible.subList(1, 6), 5, 4, 3, 2, 1));
		round(hiddenRound, t.plusSeconds(120), places(List.of(visible.get(0), visible.get(1), hidden, visible.get(3),
				visible.get(4)), 1, 2, 3, 4, 5));
		round(trashedRound, t.plusSeconds(180), places(List.of(visible.get(0), visible.get(1), visible.get(2), trashed,
				visible.get(4)), 1, 2, 3, 4, 5));
		round(deletedRound, t.plusSeconds(240), places(List.of(visible.get(0), visible.get(1), visible.get(2),
				visible.get(3), deleted), 1, 2, 3, 4, 5));
		assertThat(api.delete(full, "/api/entries/" + trashed).getStatus()).isEqualTo(204);
		assertThat(api.delete(full, "/api/entries/" + deleted).getStatus()).isEqualTo(204);
		assertThat(api.delete(full, "/api/trash/" + deleted).getStatus()).isEqualTo(204);
		assertThat(count("select count(*) from round_entry where round_id = '" + deletedRound + "'")).isEqualTo(4);
		assertThat(count("select count(*) from round_entry where round_id = '" + trashedRound + "'")).isEqualTo(5);

		MockHttpServletResponse normalResponse = api.get(normal, "/api/export");
		String normalJson = normalResponse.getContentAsString();
		assertThat(normalJson).doesNotContain(SECRET)
			.doesNotContain(hidden.toString())
			.doesNotContain(hiddenRound.toString())
			.doesNotContainIgnoringCase("hidden");
		JsonNode normalExport = read(normalResponse);
		assertThat(normalExport.get("version").asInt()).isEqualTo(10);
		JsonNode normalRounds = normalExport.get("rounds");
		assertThat(normalRounds).hasSize(2);
		assertThat(normalRounds.get(0).toString()).isEqualTo("{\"id\":\"" + earlierRound
				+ "\",\"submittedAt\":\"2026-11-01T10:00:00Z\",\"places\":[" + "{\"entry\":\"" + visible.get(5)
				+ "\",\"place\":1},{\"entry\":\"" + visible.get(4) + "\",\"place\":2},{\"entry\":\"" + visible.get(3)
				+ "\",\"place\":3},{\"entry\":\"" + visible.get(2) + "\",\"place\":4},{\"entry\":\"" + visible.get(1)
				+ "\",\"place\":5}]}");
		Map<String, String> titles = titleById(normalExport);
		assertThat(normalRounds.get(1).get("id").asString()).isEqualTo(visibleRound.toString());
		assertThat(places(normalRounds.get(1), titles).subList(0, 1)).containsExactly("V0:1");
		assertThat(places(normalRounds.get(1), titles).subList(1, 3)).containsExactlyInAnyOrder("V1:2", "V2:2");
		assertThat(places(normalRounds.get(1), titles).subList(3, 5)).containsExactly("V3:4", "V4:5");
		// every entry carries its id, which the rounds name
		normalExport.get("entries").forEach(e -> assertThat(e.get("id").asString()).isNotBlank());

		JsonNode fullExport = export(full);
		assertThat(fullExport.get("rounds").findValuesAsString("id")).containsExactly(earlierRound.toString(),
				visibleRound.toString(), hiddenRound.toString(), deletedRound.toString());
		assertThat(places(fullExport.get("rounds").get(2), titleById(fullExport))).contains(SECRET + " movie:3");
		assertThat(places(fullExport.get("rounds").get(3), titleById(fullExport))).containsExactly("V0:1", "V1:2", "V2:3",
				"V3:4");
	}

	/**
	 * Step 30: rounds a permanent delete shortened (to 4 entries with a tie, and to 3) are exported only by full mode,
	 * renumbered, and one left with a single entry is gone; export, wipe, import gives the same ratings, RDs and round
	 * counts and the same rounds, in both modes' imports (the import takes 2 to 5 places in either).
	 */
	@Test
	void shortenedRoundsGoOnlyIntoTheFullExportAndRoundTripToTheSameRatings() throws Exception {
		List<UUID> v = new ArrayList<>();
		for (int i = 0; i < 7; i++) {
			v.add(watchedMovie(full, "V" + i, false));
		}
		UUID gone = watchedMovie(full, "Gone", false);
		UUID alsoGone = watchedMovie(full, "Also gone", false);
		Instant t = Instant.parse("2026-11-01T10:00:00Z");
		UUID whole = UUID.randomUUID();
		UUID toFour = UUID.randomUUID();
		UUID toThree = UUID.randomUUID();
		UUID toOne = UUID.randomUUID();
		round(whole, t, places(v.subList(0, 5), 1, 2, 3, 4, 5));
		round(toFour, t.plusSeconds(60), places(List.of(gone, v.get(1), v.get(2), v.get(3), v.get(5)), 1, 2, 2, 4, 5));
		round(toThree, t.plusSeconds(120), places(List.of(v.get(6), gone, v.get(0), alsoGone, v.get(4)), 1, 2, 3, 3, 5));
		round(toOne, t.plusSeconds(180), places(List.of(gone, alsoGone, v.get(5)), 1, 2, 3));
		for (UUID id : List.of(gone, alsoGone)) {
			assertThat(api.delete(full, "/api/entries/" + id).getStatus()).isEqualTo(204);
		}
		assertThat(api.delete(full, "/api/trash").getStatus()).isEqualTo(204);
		Map<String, double[]> before = ratings();
		assertThat(before.get("V6")[2]).isEqualTo(1);
		assertThat(before.get("V5")[2]).as("its 3-row round lost two: only toFour is left").isEqualTo(1);

		JsonNode normalExport = export(normal);
		assertThat(normalExport.get("rounds").findValuesAsString("id")).containsExactly(whole.toString());
		JsonNode exported = export(full);
		assertThat(exported.get("rounds").findValuesAsString("id")).as("the round left with one entry is gone")
			.containsExactly(whole.toString(), toFour.toString(), toThree.toString());
		Map<String, String> titles = titleById(exported);
		assertThat(places(exported.get("rounds").get(1), titles).subList(0, 2)).containsExactlyInAnyOrder("V1:1",
				"V2:1");
		assertThat(places(exported.get("rounds").get(1), titles).subList(2, 4)).containsExactly("V3:3", "V5:4");
		assertThat(places(exported.get("rounds").get(2), titles)).containsExactly("V6:1", "V0:2", "V4:3");

		for (boolean fullImport : List.of(true, false)) {
			TestData.wipe(jdbc);
			Cookie session = fullImport ? AuthTestSupport.full(mvc) : AuthTestSupport.normal(mvc);
			MockHttpServletResponse imported = post(session, "/api/import", exported);
			assertThat(imported.getStatus()).as(imported.getContentAsString()).isEqualTo(200);
			assertSameRatings(ratings(), before);
			assertThat(jdbc.queryForList("select count(*) from round_entry group by round_id order by 1", Integer.class))
				.containsExactly(3, 4, 5);
			full = AuthTestSupport.full(mvc);
			assertThat(ExportImportTest.comparable(export(full)).get("rounds"))
				.isEqualTo(ExportImportTest.comparable(exported).get("rounds"));
		}
	}

	/**
	 * Step 30, no migration: rounds a database holds from before step 30 (a gap left by a permanent delete, a single row
	 * left) make no invalid file. The full export renumbers the gaps (1, 2, 4, 5 to 1, 2, 3, 4; 1, 2, 2, 5 to 1, 2, 2, 4)
	 * and never exports a round below 2 rows; normal mode exports neither (not 5 rows). The file imports.
	 */
	@Test
	void legacyShortRoundsAreExportedAsValidRounds() throws Exception {
		List<UUID> v = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			v.add(watchedMovie(full, "V" + i, false));
		}
		Instant t = Instant.parse("2026-11-01T10:00:00Z");
		UUID gap = UUID.randomUUID();
		UUID tiedGap = UUID.randomUUID();
		UUID single = UUID.randomUUID();
		round(gap, t, places(v.subList(0, 4), 1, 2, 4, 5));
		round(tiedGap, t.plusSeconds(60), places(v.subList(1, 5), 1, 2, 2, 5));
		round(single, t.plusSeconds(120), places(v.subList(2, 3), 3));

		assertThat(export(normal).get("rounds")).isEmpty();
		JsonNode exported = export(full);
		assertThat(exported.get("rounds").findValuesAsString("id")).containsExactly(gap.toString(), tiedGap.toString());
		Map<String, String> titles = titleById(exported);
		assertThat(places(exported.get("rounds").get(0), titles)).containsExactly("V0:1", "V1:2", "V2:3", "V3:4");
		assertThat(places(exported.get("rounds").get(1), titles).subList(0, 1)).containsExactly("V1:1");
		assertThat(places(exported.get("rounds").get(1), titles).subList(1, 3)).containsExactlyInAnyOrder("V2:2", "V3:2");
		assertThat(places(exported.get("rounds").get(1), titles).subList(3, 4)).containsExactly("V4:4");
		// the export doesn't change the stored rows (only a permanent delete's rebuild does)
		assertThat(jdbc.queryForList("select place from round_entry where round_id = ? order by place", Integer.class,
				gap)).containsExactly(1, 2, 4, 5);

		TestData.wipe(jdbc);
		full = AuthTestSupport.full(mvc);
		MockHttpServletResponse imported = post(full, "/api/import", exported);
		assertThat(imported.getStatus()).as(imported.getContentAsString()).isEqualTo(200);
		assertThat(count("select count(distinct round_id) from round_entry")).isEqualTo(2);
		assertThat(count("select count(*) from round_entry")).isEqualTo(8);
	}

	/**
	 * Step 30: the import takes rounds of 2 to 5 places in normal mode too, each in competition numbering over its size
	 * (ties kept), and replays them like the full rounds.
	 */
	@Test
	void theImportTakesRoundsOfTwoToFivePlacesInNormalMode() throws Exception {
		String rounds = String.join(",", fileRound("a", "2026-01-01T00:00:00Z", "e0:2", "e1:1"),
				fileRound("b", "2026-01-02T00:00:00Z", "e0:1", "e2:1", "e3:3"),
				fileRound("c", "2026-01-03T00:00:00Z", "e1:1", "e2:2", "e3:2", "e4:4"),
				fileRound("d", "2026-01-04T00:00:00Z", "e0:1", "e1:2", "e2:3", "e3:4", "e4:5"));
		MockHttpServletResponse r = post(normal, "/api/import", file(sixMovies(), rounds));
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
		assertThat(jdbc.queryForList("select count(*) from round_entry group by round_id order by 1", Integer.class))
			.containsExactly(2, 3, 4, 5);
		Map<String, double[]> ratings = ratings();
		assertThat(ratings.get("M0")[2]).isEqualTo(3);
		assertThat(ratings.get("M1")[2]).isEqualTo(3);
		assertThat(ratings.get("M5")[2]).isZero();
		assertThat(ratings.get("M1")[0]).as("won its 2-entry round").isNotEqualTo(1500);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Round trips with replay
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Plan: "The import stores the rounds and replays every round in order from the starting values to rebuild
	 * {@code rank_*}": export, wipe, import gives the same ratings, RDs and round counts (within rounding), the same
	 * rounds, and ranking is not an edit (the replay moves no {@code updated_at}).
	 */
	@Test
	void exportWipeImportInFullModeReplaysTheRoundsToTheSameRatings() throws Exception {
		List<String> quality = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			watchedMovie(full, "Movie " + i, false);
			quality.add("Movie " + i);
		}
		watchedMovie(full, SECRET + " A", true);
		quality.add(2, SECRET + " A");
		UUID series = api.createId(full, series("Series"));
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'IN_PROGRESS')", UUID.randomUUID(),
				series);
		quality.add(5, "Series");
		api.createId(full, movie("Not watched"));
		rank(full, quality, 15);
		Map<String, double[]> before = ratings();
		assertThat(before.get("Not watched")[2]).isZero();
		JsonNode exported = export(full);
		assertThat(exported.get("rounds")).hasSize(15);
		List<String> times = exported.get("rounds").findValuesAsString("submittedAt");
		assertThat(times).isSortedAccordingTo(Comparator.comparing(Instant::parse));

		TestData.wipe(jdbc);
		full = AuthTestSupport.full(mvc);
		Instant beforeImport = Instant.now();
		MockHttpServletResponse imported = post(full, "/api/import", exported);
		assertThat(imported.getStatus()).as(imported.getContentAsString()).isEqualTo(200);
		assertThat(read(imported).toString()).isEqualTo("{\"imported\":11,\"skipped\":0}");

		assertSameRatings(ratings(), before);
		assertThat(count("select count(*) from round_entry")).isEqualTo(75);
		assertThat(count("select count(distinct round_id) from round_entry")).isEqualTo(15);
		assertThat(jdbc.queryForList("select distinct submitted_at from round_entry order by 1", Timestamp.class)
			.stream()
			.map(ts -> ts.toInstant().toString())
			.toList()).containsExactlyElementsOf(times.stream().map(s -> Instant.parse(s).toString()).toList());
		assertThat(ExportImportTest.comparable(export(full))).isEqualTo(ExportImportTest.comparable(exported));
		// the rounds got new ids (a file can be imported twice without two rounds sharing one)
		assertThat(jdbc.queryForList("select distinct round_id from round_entry", UUID.class).stream().map(UUID::toString))
			.doesNotContainAnyElementsOf(exported.get("rounds").findValuesAsString("id"));
		// ranking is not an edit: the entries were persisted in file order and the replay moved no updated_at past the
		// last one (the unranked "Not watched", the newest entry, last in the file)
		Timestamp last = jdbc.queryForObject("select updated_at from entry where title = 'Not watched'", Timestamp.class);
		assertThat(last.toInstant()).isAfterOrEqualTo(beforeImport.minusSeconds(1));
		assertThat(jdbc.queryForObject("select count(*) from entry where rank_rounds > 0 and updated_at > ?",
				Integer.class, last)).isZero();
		assertThat(count("select count(*) from entry where rank_rounds > 0")).isEqualTo(10);

		// the scores the API shows are the ones before the wipe, too: a second import of the same file replays its own
		// copies the same way
		assertThat(post(full, "/api/import", exported).getStatus()).isEqualTo(200);
		assertThat(count("select count(distinct round_id) from round_entry")).isEqualTo(30);
		assertThat(count("select count(*) from (select round_id from round_entry group by round_id"
				+ " having count(*) <> 5) r")).isZero();
		jdbc.query("select title, rank_rating from entry", rs -> {
			assertThat(rs.getDouble(2)).as(rs.getString(1)).isCloseTo(before.get(rs.getString(1))[0], TOLERANCE);
		});
	}

	/**
	 * Normal mode: its export has only the rounds of visible entries, and importing it in normal mode replays exactly
	 * those (the full-mode round with the hidden entry is absent; the ratings follow from the visible rounds alone).
	 */
	@Test
	void aNormalModeRoundTripReplaysOnlyTheRoundsOfVisibleEntries() throws Exception {
		List<UUID> visible = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			visible.add(watchedMovie(full, "V" + i, false));
		}
		UUID hidden = watchedMovie(full, SECRET + " movie", true);
		Instant t = Instant.parse("2026-11-01T10:00:00Z");
		round(UUID.randomUUID(), t, places(visible.subList(0, 5), 1, 2, 3, 4, 5));
		round(UUID.randomUUID(), t.plusSeconds(60), places(List.of(hidden, visible.get(1), visible.get(2),
				visible.get(3), visible.get(5)), 1, 2, 3, 4, 5));
		round(UUID.randomUUID(), t.plusSeconds(120), places(visible.subList(1, 6), 1, 1, 3, 3, 5));
		JsonNode exported = export(normal);
		assertThat(exported.get("rounds")).hasSize(2);

		jdbc.update("delete from entry");
		MockHttpServletResponse imported = post(normal, "/api/import", exported);
		assertThat(imported.getStatus()).isEqualTo(200);
		assertThat(imported.getContentAsString()).doesNotContainIgnoringCase("hidden");
		assertThat(count("select count(distinct round_id) from round_entry")).isEqualTo(2);
		assertThat(count("select count(*) from entry where hidden")).isZero();
		Map<String, double[]> after = ratings();
		assertThat(after.get("V0")[2]).isEqualTo(1);
		assertThat(after.get("V1")[2]).isEqualTo(2);
		assertThat(after.get("V5")[2]).isEqualTo(1);
		assertThat(after.get("V0")[0]).as("best of its only round").isGreaterThan(1500);
		// the same rounds imported again in full mode give the same values: the replay is the same either way
		jdbc.update("delete from entry");
		assertThat(post(full, "/api/import", exported).getStatus()).isEqualTo(200);
		assertSameRatings(ratings(), after);
		JsonNode entry = EntryApi.ok(api.get(normal, "/api/entries?size=50"));
		entry.get("items").forEach(item -> assertThat(item.has("score")).as(item.get("title").asString()).isTrue());
	}

	/** Plan: "replays every round in order": the order is {@code submittedAt}'s, not the file's, and it matters. */
	@Test
	void theReplayFollowsSubmittedAtNotTheFileOrder() throws Exception {
		String r0 = fileRound("a", "2026-01-01T00:00:00Z", "e0:1", "e1:2", "e2:3", "e3:4", "e4:5");
		String r1 = fileRound("b", "2026-01-02T00:00:00Z", "e4:1", "e5:2", "e0:3", "e1:4", "e2:5");
		String r2 = fileRound("c", "2026-01-03T00:00:00Z", "e3:1", "e2:2", "e5:3", "e1:3", "e0:5");
		assertThat(post(normal, "/api/import", file(sixMovies(), String.join(",", r0, r1, r2))).getStatus())
			.isEqualTo(200);
		Map<String, double[]> inOrder = ratings();
		jdbc.update("delete from entry");
		assertThat(post(normal, "/api/import", file(sixMovies(), String.join(",", r2, r0, r1))).getStatus())
			.isEqualTo(200);
		assertSameRatings(ratings(), inOrder);
		// with the times of the first and the last round swapped, the result differs
		jdbc.update("delete from entry");
		String r0Late = r0.replace("2026-01-01", "2026-01-04");
		assertThat(post(normal, "/api/import", file(sixMovies(), String.join(",", r0Late, r1, r2))).getStatus())
			.isEqualTo(200);
		assertThat(ratings().get("M0")[0]).isNotCloseTo(inOrder.get("M0")[0], Offset.offset(1e-6));
		assertThat(ratings().get("M0")[2]).isEqualTo(3);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Validation, skipping, older files
	// -----------------------------------------------------------------------------------------------------------------

	/** Plan: "A round naming an entry that isn't in the file → 400 {@code rounds[2].places[0].entry}"; all or nothing. */
	@Test
	void badRoundsAreA400KeyedByPositionAndNothingIsWritten() throws Exception {
		String entries = sixMovies() + ",{\"id\":\"e0\",\"type\":\"MOVIE\",\"title\":\"Twice\"},"
				+ "{\"id\":\" \",\"type\":\"MOVIE\",\"title\":\"Blank\"}";
		String rounds = String.join(",", fileRound("ok", "2026-01-01T00:00:00Z", "e0:1", "e1:2", "e2:3", "e3:4", "e4:5"),
				fileRound("x1", "2026-01-01T00:00:00Z", "e0:1", "e1:2", "e2:3", "e3:4", "e4:5"),
				fileRound("x2", "2026-01-01T00:00:00Z", "nope:1", "e1:2", "e2:3", "e3:4", "e4:5"),
				fileRound("ok", "2026-01-01T00:00:00Z", "e0:1", "e1:2", "e2:3", "e3:4", "e5:5"),
				"{\"id\":\"x4\",\"places\":[{\"entry\":\"e0\",\"place\":1}]}",
				fileRound("x5", "2026-01-01T00:00:00Z", "e0:1", "e0:2", "e2:3", "e3:4", "e4:5"),
				fileRound("x6", "2026-01-01T00:00:00Z", "e0:1", "e1:1", "e2:1", "e3:5", "e4:5"),
				"{\"id\":\"x7\",\"submittedAt\":\"2026-01-01T00:00:00Z\",\"places\":[{\"entry\":\"e0\"},"
						+ "{\"entry\":\"e1\",\"place\":2},{\"entry\":\"e2\",\"place\":3},{\"entry\":\"e3\",\"place\":4},"
						+ "{\"entry\":\"e4\",\"place\":5}]}",
				fileRound("x8", "2026-01-01T00:00:00Z", "e0:1", "e1:2", "e2:4"),
				fileRound("x9", "2026-01-01T00:00:00Z", "e0:1", "e1:2", "e2:3", "e3:4", "e4:5", "e5:6"));
		for (String url : List.of("/api/import/preview", "/api/import")) {
			MockHttpServletResponse r = post(normal, url, file(entries, rounds));
			assertThat(r.getStatus()).as(url).isEqualTo(400);
			JsonNode errors = read(r).get("errors");
			assertThat(errors.toString()).as(url).doesNotContain("rounds[0]").doesNotContain("rounds[1]");
			assertThat(errors.get("entries[6].id").asString()).isEqualTo("is used by another entry of the file");
			assertThat(errors.get("entries[7].id").asString()).isEqualTo("must not be blank");
			assertThat(errors.get("rounds[2].places[0].entry").asString()).isEqualTo("is not an entry of the file");
			assertThat(errors.get("rounds[3].id").asString()).isEqualTo("is used by another round of the file");
			assertThat(errors.get("rounds[4].submittedAt").asString()).isEqualTo("is required");
			assertThat(errors.get("rounds[4].places").asString()).isEqualTo("must have 2 to 5 places");
			assertThat(errors.get("rounds[5].places").asString()).isEqualTo("must name different entries");
			assertThat(errors.get("rounds[6].places").asString()).contains("places 1 to 5");
			assertThat(errors.get("rounds[8].places").asString()).as("a gap in a short round")
				.isEqualTo("must be the places 1 to 3 of a round; tied entries share a place and the next place skips"
						+ " (1, 2, 2, 4)");
			assertThat(errors.get("rounds[9].places").asString()).isEqualTo("must have 2 to 5 places");
			assertThat(errors.get("rounds[7].places[0].place").asString()).isEqualTo("is required");
		}
		assertThat(count("select count(*) from entry")).isZero();
		assertThat(count("select count(*) from round_entry")).isZero();
		// a null round or place is malformed
		for (String bad : List.of("null", "{\"id\":\"n\",\"submittedAt\":\"2026-01-01T00:00:00Z\",\"places\":[null,"
				+ "{\"entry\":\"e1\",\"place\":2},{\"entry\":\"e2\",\"place\":3},{\"entry\":\"e3\",\"place\":4},"
				+ "{\"entry\":\"e4\",\"place\":5}]}")) {
			assertThat(post(normal, "/api/import", file(sixMovies(), bad)).getStatus()).as(bad).isEqualTo(400);
		}
		assertThat(count("select count(*) from entry")).isZero();
	}

	/**
	 * A round naming an entry the import skips (closest reading, plan.md doesn't say): the round is left out whole
	 * (rounds stay whole, spec 15.5); the other rounds are stored and replayed.
	 */
	@Test
	void aRoundNamingASkippedEntryIsLeftOutWhole() throws Exception {
		ObjectNode file = (ObjectNode) file(sixMovies(),
				String.join(",", fileRound("a", "2026-01-01T00:00:00Z", "e0:1", "e1:2", "e2:3", "e3:4", "e4:5"),
						fileRound("b", "2026-01-02T00:00:00Z", "e5:1", "e1:2", "e2:3", "e3:4", "e4:5")));
		ArrayNode skip = file.putArray("skip");
		skip.add(5);
		MockHttpServletResponse r = post(normal, "/api/import", file);
		assertThat(read(r).toString()).isEqualTo("{\"imported\":5,\"skipped\":1}");
		assertThat(count("select count(distinct round_id) from round_entry")).isEqualTo(1);
		assertThat(count("select count(*) from round_entry")).isEqualTo(5);
		Map<String, double[]> ratings = ratings();
		assertThat(ratings).doesNotContainKey("M5");
		for (int i = 0; i < 5; i++) {
			assertThat(ratings.get("M" + i)[2]).as("M" + i).isEqualTo(1);
		}
	}

	/**
	 * Plan: "Older files import as unranked": a version 6 file (no entry ids, no rounds) and a version 7 file without
	 * rounds; their watched entries are eligible with 0 rounds.
	 */
	@Test
	void olderFilesAndFilesWithoutRoundsImportUnranked() throws Exception {
		JsonNode v6 = JSON.readTree("{\"version\":6,\"entries\":[{\"type\":\"MOVIE\",\"status\":\"WATCHED\","
				+ "\"title\":\"Old\",\"rating\":8,\"unknownFields\":[\"rating\"],"
				+ "\"watchEvents\":[{\"watchedOn\":\"2010-01-01\"}]}]}");
		assertThat(post(normal, "/api/import", v6).getStatus()).isEqualTo(200);
		JsonNode v7 = JSON.readTree("{\"version\":7,\"entries\":[{\"id\":\"x\",\"type\":\"MOVIE\","
				+ "\"status\":\"WATCHED\",\"title\":\"New\",\"watchEvents\":[{\"watchedOn\":\"2010-01-01\"}]}]}");
		assertThat(post(normal, "/api/import", v7).getStatus()).isEqualTo(200);
		assertThat(count("select count(*) from round_entry")).isZero();
		assertThat(count("select count(*) from entry where rank_rating = 1500 and rank_rd = 500 and rank_rounds = 0"))
			.isEqualTo(2);
		JsonNode list = EntryApi.ok(api.get(normal, "/api/entries?size=50"));
		list.get("items").forEach(item -> {
			assertThat(item.get("unranked").asBoolean()).as(item.get("title").asString()).isTrue();
			assertThat(item.has("score")).isFalse();
		});
		assertThat(EntryApi.ok(api.get(normal, "/api/export")).get("rounds")).isEmpty();
	}

}
