package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.whole;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.security.AuthTestSupport;
import com.pmdb.service.RoundTokens;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * The ranking endpoints (step 23.4, plan.md → Feature 14 "Endpoints and hidden mode"): {@code GET /api/ranking/round},
 * {@code POST /api/ranking/rounds} and {@code GET /api/ranking/status}, with hidden entries seeded. Normal mode never
 * gets, counts or submits a hidden entry; every refused submit is the same plain 400 and changes nothing; a stored
 * round is 5 rows plus the new ratings in one transaction and doesn't count as an edit.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class RankingApiTest {

	static final String SECRET = "zzsecret";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	RoundTokens tokens;

	EntryApi api;

	Cookie normal;

	Cookie full;

	@BeforeEach
	void login() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	/** An entry with a watch event (eligible), by SQL; hidden ones carry the marker in their title. */
	private UUID eligible(boolean hidden) {
		UUID id = entry(hidden);
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2000-01-01')", UUID.randomUUID(),
				id);
		return id;
	}

	private UUID entry(boolean hidden) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, hidden) values (?, 'MOVIE', ?, ?)", id,
				(hidden ? SECRET + " " : "Movie ") + id, hidden);
		return id;
	}

	private List<UUID> visible(int count) {
		List<UUID> ids = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			ids.add(eligible(false));
		}
		return ids;
	}

	private JsonNode pick(Cookie session, String query) throws Exception {
		MockHttpServletResponse r = api.get(session, "/api/ranking/round" + query);
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
		return read(r);
	}

	private static List<UUID> ids(JsonNode round) {
		List<UUID> ids = new ArrayList<>();
		round.get("entries").forEach(e -> ids.add(UUID.fromString(e.get("id").asString())));
		return ids;
	}

	private MockHttpServletResponse submit(Cookie session, String json) throws Exception {
		return api.send(session, HttpMethod.POST, "/api/ranking/rounds", json);
	}

	/** The submit body: each entry with its place. */
	private static String body(String token, Map<UUID, Integer> places) {
		StringBuilder json = new StringBuilder("{\"token\":\"" + token + "\",\"places\":[");
		places.forEach((id, place) -> json.append("{\"entry\":\"").append(id).append("\",\"place\":").append(place)
			.append("},"));
		json.setLength(json.length() - 1);
		return json.append("]}").toString();
	}

	/** Places 1 to 5 in the order of {@code best} (entry ids), best first. */
	private static Map<UUID, Integer> inOrder(List<UUID> best) {
		Map<UUID, Integer> places = new java.util.LinkedHashMap<>();
		for (int i = 0; i < best.size(); i++) {
			places.put(best.get(i), i + 1);
		}
		return places;
	}

	private int storedRows() {
		return jdbc.queryForObject("select count(*) from round_entry", Integer.class);
	}

	private int rankedEntries() {
		return jdbc.queryForObject("select count(*) from entry where rank_rounds > 0 or rank_rating <> 1500"
				+ " or rank_rd <> 500", Integer.class);
	}

	@Test
	void theStatusCountsOnlyTheSessionsEligibleEntries() throws Exception {
		visible(4);
		eligible(true);
		entry(false); // no watch history
		UUID trashed = eligible(false);
		jdbc.update("update entry set deleted_at = now() where id = ?", trashed);

		MockHttpServletResponse status = api.get(normal, "/api/ranking/status");
		assertThat(read(status).toString()).isEqualTo("{\"needsRounds\":false,\"canRank\":false,\"unranked\":4}");
		assertThat(read(api.get(full, "/api/ranking/status")).toString())
			.isEqualTo("{\"needsRounds\":true,\"canRank\":true,\"unranked\":5}");
		// fewer than 5: no round, an empty 204
		MockHttpServletResponse none = api.get(normal, "/api/ranking/round");
		assertThat(none.getStatus()).isEqualTo(204);
		assertThat(none.getContentAsString()).isEmpty();
		assertThat(ids(pick(full, ""))).hasSize(5);
	}

	@Test
	void aRoundHasFiveEntriesTheSessionSeesWithOnlyWhatIsNeededToJudgeThem() throws Exception {
		List<UUID> visible = visible(6);
		jdbc.update("update entry set release_date = '1995-12-15', poster_path = '/heat.jpg' where id = ?",
				visible.get(0));
		UUID hidden = eligible(true);
		UUID hiddenToo = eligible(true);
		Set<UUID> seen = new HashSet<>();
		for (String query : List.of("", "?include=" + hidden, "?include=" + hiddenToo, "?include=not-an-id",
				"?include=" + UUID.randomUUID(), "?include=")) {
			for (int i = 0; i < 10; i++) {
				MockHttpServletResponse r = api.get(normal, "/api/ranking/round" + query);
				assertThat(r.getStatus()).as(query).isEqualTo(200);
				assertThat(r.getContentAsString()).doesNotContain(SECRET)
					.doesNotContainIgnoringCase("hidden")
					.doesNotContainIgnoringCase("rank")
					.doesNotContainIgnoringCase("rating");
				JsonNode round = read(r);
				assertThat(round.propertyNames()).containsExactlyInAnyOrder("token", "entries");
				List<UUID> ids = ids(round);
				assertThat(ids).hasSize(5).doesNotHaveDuplicates().isSubsetOf(visible);
				seen.addAll(ids);
			}
		}
		assertThat(seen).containsExactlyInAnyOrderElementsOf(visible);
		// the entry fields: id, type, title, and year and poster when it has them
		for (int i = 0; i < 20; i++) {
			for (JsonNode e : pick(normal, "?include=" + visible.get(0)).get("entries")) {
				if (e.get("id").asString().equals(visible.get(0).toString())) {
					assertThat(e.toString()).isEqualTo("{\"id\":\"" + visible.get(0)
							+ "\",\"type\":\"MOVIE\",\"title\":\"Movie " + visible.get(0)
							+ "\",\"year\":1995,\"posterPath\":\"/heat.jpg\"}");
				}
				else {
					assertThat(e.propertyNames()).containsExactlyInAnyOrder("id", "type", "title");
				}
			}
			assertThat(ids(pick(normal, "?include=" + visible.get(5)))).contains(visible.get(5));
			assertThat(ids(pick(full, "?include=" + hidden))).contains(hidden);
		}
		// picking stores nothing
		assertThat(storedRows()).isZero();
	}

	@Test
	void aSubmittedRoundIsStoredWithTheNewRatingsAndIsNotAnEdit() throws Exception {
		List<UUID> ids = visible(5);
		eligible(true);
		Map<String, Object> before = jdbc.queryForMap("select min(updated_at) as a, max(updated_at) as b from entry");
		JsonNode round = pick(normal, "");
		assertThat(ids(round)).containsExactlyInAnyOrderElementsOf(ids);

		MockHttpServletResponse r = submit(normal, body(round.get("token").asString(), inOrder(ids)));
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(204);
		assertThat(r.getContentAsString()).isEmpty();

		// one round: 5 rows with one round id and one time, the places as sent
		assertThat(jdbc.queryForObject("select count(distinct round_id) from round_entry", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(distinct submitted_at) from round_entry", Integer.class))
			.isEqualTo(1);
		for (int i = 0; i < ids.size(); i++) {
			assertThat(jdbc.queryForObject("select place from round_entry where entry_id = ?", Integer.class, ids.get(i)))
				.isEqualTo(i + 1);
		}
		// spec 6, test vector 1
		double[] expected = { 1957.4, 1728.7, 1500.0, 1271.3, 1042.6 };
		for (int i = 0; i < ids.size(); i++) {
			Map<String, Object> row = jdbc.queryForMap("select rank_rating, rank_rd, rank_rounds from entry where id = ?",
					ids.get(i));
			assertThat((Double) row.get("rank_rating")).isCloseTo(expected[i], within(0.05));
			assertThat((Double) row.get("rank_rd")).isCloseTo(273.0, within(0.05));
			assertThat(row.get("rank_rounds")).isEqualTo(1);
		}
		// ranking is not an edit: updated_at stays
		assertThat(jdbc.queryForMap("select min(updated_at) as a, max(updated_at) as b from entry")).isEqualTo(before);
		assertThat(read(api.get(normal, "/api/ranking/status")).toString())
			.isEqualTo("{\"needsRounds\":true,\"canRank\":true,\"unranked\":0}");
		// full mode still has its hidden entry unranked
		assertThat(read(api.get(full, "/api/ranking/status")).get("unranked").asInt()).isEqualTo(1);
	}

	@Test
	void everyRefusedRoundGetsTheSameAnswerAndChangesNothing() throws Exception {
		visible(6);
		UUID hidden = eligible(true);
		JsonNode round = pick(normal, "");
		String token = round.get("token").asString();
		List<UUID> ids = ids(round);
		UUID other = jdbc.queryForList("select id from entry where not hidden", UUID.class)
			.stream()
			.filter(id -> !ids.contains(id))
			.findFirst()
			.orElseThrow();

		MockHttpServletResponse reference = submit(normal, body("garbage", inOrder(ids)));
		assertThat(reference.getStatus()).isEqualTo(400);
		assertThat(reference.getContentAsString())
			.isEqualTo("{\"errors\":{\"round\":\"can't be saved; rank a new round\"}}");

		Cookie otherNormal = AuthTestSupport.normal(mvc);
		JsonNode fullRound = pick(full, "?include=" + hidden);
		String fullToken = fullRound.get("token").asString();
		List<UUID> fullIds = ids(fullRound);
		String expired = tokens.issue(new RoundTokens.Round(UUID.randomUUID(), ids),
				Instant.now().minus(RoundTokens.MAX_AGE).minus(Duration.ofMinutes(1)), normal.getValue());
		Map<UUID, Integer> tied = inOrder(ids); // 1, 2, 2, 3, 4: not competition numbering (1, 2, 2, 4, 5 is)
		tied.put(ids.get(2), 2);
		tied.put(ids.get(3), 3);
		tied.put(ids.get(4), 4);
		Map<UUID, Integer> four = inOrder(ids.subList(0, 4));
		Map<UUID, Integer> foreign = inOrder(ids);
		foreign.remove(ids.get(4));
		foreign.put(other, 5);
		Map<UUID, Integer> withHidden = inOrder(ids);
		withHidden.remove(ids.get(4));
		withHidden.put(hidden, 5);
		Map<UUID, Integer> zero = inOrder(ids);
		zero.put(ids.get(0), 0);
		Map<UUID, Integer> six = inOrder(ids);
		six.put(ids.get(4), 6);
		String duplicate = body(token, inOrder(ids)).replace(ids.get(4).toString(), ids.get(3).toString());
		List<String> refused = List.of(body("", inOrder(ids)), body(token + "x", inOrder(ids)),
				body(token, tied), body(token, four), body(token, foreign), body(token, withHidden), body(token, zero),
				body(token, six), duplicate, body(token, inOrder(ids)).replace("\"place\":3", "\"place\":null"),
				"{\"token\":\"" + token + "\"}", "{\"places\":[]}", "{}", "null", body(expired, inOrder(ids)),
				body(fullToken, inOrder(fullIds)));
		for (String json : refused) {
			assertThat(whole(submit(normal, json))).as(json).isEqualTo(whole(reference));
		}
		assertThat(whole(api.send(normal, HttpMethod.POST, "/api/ranking/rounds", null))).isEqualTo(whole(reference));
		// the round of one normal session is refused in another normal session
		assertThat(whole(submit(otherNormal, body(token, inOrder(ids))))).isEqualTo(whole(reference));
		assertThat(storedRows()).isZero();
		assertThat(rankedEntries()).isZero();

		// the right session with the right places is accepted once
		assertThat(submit(normal, body(token, inOrder(ids))).getStatus()).isEqualTo(204);
		assertThat(storedRows()).isEqualTo(5);
		Map<String, Object> after = jdbc.queryForMap("select sum(rank_rating) as r, sum(rank_rounds) as n from entry");
		assertThat(whole(submit(normal, body(token, inOrder(ids))))).isEqualTo(whole(reference));
		assertThat(storedRows()).isEqualTo(5);
		assertThat(jdbc.queryForMap("select sum(rank_rating) as r, sum(rank_rounds) as n from entry")).isEqualTo(after);
		// and the full session's token, refused in the normal session, works in its own session, with a tie (1, 2, 2, 4, 5)
		Map<UUID, Integer> fullTied = inOrder(fullIds);
		fullTied.put(fullIds.get(2), 2);
		assertThat(submit(full, body(fullToken, fullTied)).getStatus()).isEqualTo(204);
		assertThat(storedRows()).isEqualTo(10);
		assertThat(jdbc.queryForObject("select count(*) from round_entry where place = 2", Integer.class)).isEqualTo(3);
	}

	@Test
	void aRoundWhoseEntryLeftThePoolSinceThePickIsRefused() throws Exception {
		List<UUID> ids = visible(5);
		String reference = submit(normal, body("garbage", inOrder(ids))).getContentAsString();

		// trashed
		String token = pick(normal, "").get("token").asString();
		assertThat(api.delete(normal, "/api/entries/" + ids.get(0)).getStatus()).isEqualTo(204);
		MockHttpServletResponse r = submit(normal, body(token, inOrder(ids)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(r.getContentAsString()).isEqualTo(reference);
		assertThat(api.post(normal, "/api/trash/" + ids.get(0) + "/restore").getStatus()).isEqualTo(200);

		// its last watch log removed
		token = pick(normal, "").get("token").asString();
		jdbc.update("delete from watch_event where entry_id = ?", ids.get(1));
		r = submit(normal, body(token, inOrder(ids)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(r.getContentAsString()).isEqualTo(reference);
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2000-01-01')", UUID.randomUUID(),
				ids.get(1));

		// hidden in full mode: the normal session's round is refused like any other, the full session would see it
		token = pick(normal, "").get("token").asString();
		jdbc.update("update entry set hidden = true where id = ?", ids.get(2));
		r = submit(normal, body(token, inOrder(ids)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(r.getContentAsString()).isEqualTo(reference).doesNotContainIgnoringCase("hidden");
		assertThat(storedRows()).isZero();
		assertThat(rankedEntries()).isZero();
		String fullToken = pick(full, "").get("token").asString();
		assertThat(submit(full, body(fullToken, inOrder(ids))).getStatus()).isEqualTo(204);
	}

	@Test
	void withoutASessionEveryRankingEndpointIsA401() throws Exception {
		visible(5);
		assertThat(api.send(null, HttpMethod.GET, "/api/ranking/round", null).getStatus()).isEqualTo(401);
		assertThat(api.send(null, HttpMethod.GET, "/api/ranking/status", null).getStatus()).isEqualTo(401);
		String token = pick(normal, "").get("token").asString();
		assertThat(api.send(null, HttpMethod.POST, "/api/ranking/rounds", "{\"token\":\"" + token + "\"}").getStatus())
			.isEqualTo(401);
		// a logged-out session's token is refused too
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/logout")
			.cookie(normal));
		assertThat(submit(normal, "{\"token\":\"" + token + "\"}").getStatus()).isEqualTo(401);
		assertThat(storedRows()).isZero();
	}

}
