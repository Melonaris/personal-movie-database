package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.ok;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * Studios and networks from TMDB (step 21, plan.md → Feature 12 "Source: TMDB", "Screens"): the preview and the
 * comparison screen carry them as {@code {tmdbId, name}} in TMDB's order, the client sends the ticked ones back as
 * {@code tmdbStudioIds} / {@code tmdbNetworkIds}, and they are linked by their TMDB id like genres. Heat (949): Warner
 * Bros. Pictures 174, Regency Enterprises 508, Forward Pass 675. Breaking Bad (1396): Sony Pictures Television 11073,
 * High Bridge Productions 33742, Gran Via Productions 2605; network AMC 174 (another id space).
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class TmdbStudioNetworkTest {

	static final String SECRET = "zzsecret";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	WireMockServer tmdb;

	@Autowired
	CacheManager caches;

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

	private UUID label(String table, String name, boolean hidden, Integer tmdbId) {
		UUID id = UUID.randomUUID();
		String idColumn = table.equals("studio") ? "tmdb_company_id" : "tmdb_network_id";
		jdbc.update("insert into " + table + " (id, name, hidden, " + idColumn + ") values (?, ?, ?, ?)", id, name,
				hidden, tmdbId);
		return id;
	}

	private JsonNode created(Cookie session, EntryApi.Body body) throws Exception {
		MockHttpServletResponse r = api.create(session, body);
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(201);
		return read(r);
	}

	private static EntryApi.Body heat() {
		return movie("Heat").known("tmdbId", 949);
	}

	private static EntryApi.Body breakingBad() {
		return series("Breaking Bad").known("tmdbId", 1396);
	}

	private JsonNode diff(Cookie session, UUID id) throws Exception {
		return ok(api.get(session, "/api/entries/" + id + "/tmdb-diff"));
	}

	@Test
	void thePreviewCarriesTmdbsStudiosAndASeriesNetworksInTmdbsOrder() throws Exception {
		for (Cookie session : List.of(normal, full)) {
			JsonNode heat = ok(api.get(session, "/api/tmdb/preview?type=MOVIE&tmdbId=949"));
			assertThat(heat.get("studios").toString()).isEqualTo("[{\"tmdbId\":174,\"name\":\"Warner Bros. Pictures\"},"
					+ "{\"tmdbId\":508,\"name\":\"Regency Enterprises\"},{\"tmdbId\":675,\"name\":\"Forward Pass\"}]");
			assertThat(heat.has("networks")).as("a movie has none").isFalse();
			JsonNode bb = ok(api.get(session, "/api/tmdb/preview?type=SERIES&tmdbId=1396"));
			assertThat(bb.get("studios").findValuesAsString("name")).containsExactly("Sony Pictures Television",
					"High Bridge Productions", "Gran Via Productions");
			assertThat(bb.get("networks").toString()).isEqualTo("[{\"tmdbId\":174,\"name\":\"AMC\"}]");
		}
		// a title TMDB lists none for: an empty list
		assertThat(ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=990101")).get("studios")).isEmpty();
	}

	@Test
	void tickedTmdbStudiosAndNetworksAreLinkedByTheirTmdbIdOnceAndShared() throws Exception {
		JsonNode heat = created(normal, heat().with("tmdbStudioIds", List.of(174)));
		assertThat(heat.get("studios").findValuesAsString("name")).containsExactly("Warner Bros. Pictures");
		assertThat(heat.get("fieldStates").get("studio").asString()).isEqualTo("KNOWN");
		JsonNode bb = created(normal, breakingBad().with("tmdbStudioIds", List.of(2605, 11073))
			.with("tmdbNetworkIds", List.of(174))
			.known("studio", List.of("My Own")));
		assertThat(bb.get("studios").findValuesAsString("name")).as("names and ids: the union, by name")
			.containsExactly("Gran Via Productions", "My Own", "Sony Pictures Television");
		assertThat(bb.get("networks").findValuesAsString("name")).containsExactly("AMC");
		// AMC's network id 174 is not Warner's company id 174
		assertThat(jdbc.queryForObject("select tmdb_network_id from network", Integer.class)).isEqualTo(174);
		assertThat(jdbc.queryForObject("select count(*) from studio where tmdb_company_id = 174", Integer.class))
			.isEqualTo(1);

		// the same TMDB studio again: the same row
		created(normal, movie("Heat 2").known("tmdbId", 550000).with("tmdbStudioIds", List.of(174, 508)));
		assertThat(jdbc.queryForObject("select count(*) from studio where tmdb_company_id = 174", Integer.class))
			.isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from studio", Integer.class)).isEqualTo(5);
	}

	@Test
	void aHandTypedNameGetsTheTmdbIdWhenItIsTheOnlyCandidate() throws Exception {
		created(normal, movie("Own").known("studio", List.of("warner bros. pictures")));
		JsonNode heat = created(normal, heat().with("tmdbStudioIds", List.of(174)));
		assertThat(heat.get("studios").findValuesAsString("name")).as("the existing spelling")
			.containsExactly("warner bros. pictures");
		assertThat(jdbc.queryForObject("select tmdb_company_id from studio", Integer.class)).isEqualTo(174);

		// two hand-typed candidates of one name: none gets the id, a new one is created
		created(normal, movie("A").known("studio", List.of("Regency Enterprises")));
		label("studio", "REGENCY ENTERPRISES", false, null);
		jdbc.update("insert into entry_studio select e.id, s.id from entry e, studio s where e.title = 'A'"
				+ " and s.name = 'REGENCY ENTERPRISES'");
		created(normal, movie("Heat again").known("tmdbId", 949).with("tmdbStudioIds", List.of(508)));
		assertThat(jdbc.queryForObject("select count(*) from studio where lower(name) = 'regency enterprises'",
				Integer.class)).isEqualTo(3);
		assertThat(jdbc.queryForObject("select name from studio where tmdb_company_id = 508", String.class))
			.isEqualTo("Regency Enterprises");
	}

	@Test
	void tmdbIdsNeedTheEntrysTmdbTitleAndMustBeAmongItsCandidates() throws Exception {
		MockHttpServletResponse r = api.create(normal, movie("No TMDB").with("tmdbStudioIds", List.of(174)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("studio").asString()).isEqualTo("TMDB studios need the entry's TMDB id");

		r = api.create(normal, heat().with("tmdbStudioIds", List.of(3)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("studio").asString())
			.isEqualTo("TMDB studio 3 is not a studio of this title on TMDB");

		r = api.create(normal, breakingBad().with("tmdbNetworkIds", List.of(49)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("network").asString())
			.isEqualTo("TMDB network 49 is not a network of this title on TMDB");

		r = api.create(normal, heat().with("tmdbNetworkIds", List.of(174)));
		assertThat(r.getStatus()).as("networks are for series").isEqualTo(400);
		assertThat(read(r).get("errors").get("network").asString()).isEqualTo("Network does not apply to MOVIE");

		r = api.create(normal, movie("Lost film").known("tmdbId", 1).with("tmdbStudioIds", List.of(174)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("tmdbId").asString()).contains("TMDB has no MOVIE");

		r = api.create(normal, heat().with("tmdbStudioIds", List.of(0)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(r.getContentAsString()).contains("must only contain TMDB company ids");
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from studio", Integer.class)).isZero();
	}

	/**
	 * An empty TMDB id list resolves nothing, so it never asks TMDB and needs no TMDB id (review R106, the directors'
	 * rule): {@code []} with no names clears like {@code "studios": []}, with names it sets them.
	 */
	@Test
	void anEmptyTmdbIdListNeverAsksTmdb() throws Exception {
		UUID own = api.createId(normal, movie("Own"));
		JsonNode r = ok(api.update(normal, own, body().with("tmdbStudioIds", List.of())));
		assertThat(r.get("studios")).isEmpty();
		assertThat(jdbc.queryForObject("select count(*) from studio", Integer.class)).isZero();
		UUID ownSeries = api.createId(normal, series("Own series").known("network", List.of("Mine")));
		r = ok(api.update(normal, ownSeries, body().with("tmdbNetworkIds", List.of())));
		assertThat(r.get("networks")).as("cleared like an empty name list").isEmpty();

		caches.getCacheNames().forEach(name -> caches.getCache(name).clear());
		tmdb.resetRequests();
		UUID heat = api.createId(normal, heat());
		r = ok(api.update(normal, heat, body().with("tmdbStudioIds", List.of()).known("studio", List.of("A24"))));
		assertThat(r.get("studios").findValuesAsString("name")).containsExactly("A24");
		JsonNode bb = created(normal, breakingBad().with("tmdbStudioIds", List.of()).with("tmdbNetworkIds", List.of())
			.known("network", List.of("AMC")));
		assertThat(bb.get("networks").findValuesAsString("name")).containsExactly("AMC");
		assertThat(tmdb.getAllServeEvents()).as("no TMDB request").isEmpty();
	}

	/**
	 * Checklist (Feature 12 → "Hidden mode"): a hidden studio or network is left out of the normal-mode preview and
	 * comparison screen (residual risk 1), and sending its TMDB id links it silently without ever showing it (residual
	 * risk 4); full mode sees it.
	 */
	@Test
	void inNormalModeHiddenOnesAreLeftOutAndLinkedSilentlyByTheirId() throws Exception {
		UUID warner = label("studio", SECRET + " warner", true, 174);
		UUID amc = label("network", SECRET + " amc", true, 174);

		MockHttpServletResponse preview = api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=949");
		assertThat(read(preview).get("studios").findValuesAsString("name")).containsExactly("Regency Enterprises",
				"Forward Pass");
		assertThat(preview.getContentAsString()).doesNotContain("Warner").doesNotContainIgnoringCase("hidden");
		assertThat(ok(api.get(normal, "/api/tmdb/preview?type=SERIES&tmdbId=1396")).get("networks")).isEmpty();
		assertThat(ok(api.get(full, "/api/tmdb/preview?type=MOVIE&tmdbId=949")).get("studios")
			.findValuesAsString("name")).as("TMDB's names").contains("Warner Bros. Pictures");

		// residual risk 4: the id sent anyway links the hidden row; the entry comes back without it
		JsonNode heat = created(normal, heat().with("tmdbStudioIds", List.of(174, 508)));
		assertThat(heat.get("studios").findValuesAsString("name")).containsExactly("Regency Enterprises");
		assertThat(heat.toString()).doesNotContain(SECRET);
		UUID heatId = UUID.fromString(heat.get("id").asString());
		assertThat(jdbc.queryForObject("select count(*) from entry_studio where studio_id = ?", Integer.class, warner))
			.isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from studio where tmdb_company_id = 174", Integer.class))
			.as("no visible duplicate").isEqualTo(1);
		// the normal preview ticks the first visible one only: the hidden one is not added on its own (As built)
		JsonNode bb = created(normal, breakingBad().with("tmdbNetworkIds", List.of()));
		assertThat(jdbc.queryForObject("select count(*) from entry_network where network_id = ?", Integer.class, amc))
			.isZero();
		assertThat(bb.get("networks")).isEmpty();

		// the comparison screen: the hidden one is no candidate and never differs because of it
		JsonNode d = diff(normal, heatId);
		assertThat(d.get("differing").toString()).doesNotContain("studio");
		assertThat(d.toString()).doesNotContain(SECRET).doesNotContain("Warner");
		// taking TMDB's over in normal mode replaces the visible ones, the hidden link stays
		api.update(normal, heatId, body().with("tmdbStudioIds", List.of(675)));
		assertThat(jdbc.queryForList("select s.name from entry_studio es join studio s on s.id = es.studio_id"
				+ " where es.entry_id = ? order by s.name", String.class, heatId)).containsExactly("Forward Pass",
						SECRET + " warner");
		assertThat(read(api.entry(full, heatId)).get("studios").findValuesAsString("name")).containsExactly(
				"Forward Pass", SECRET + " warner");
	}

	/**
	 * Review R107: plan.md Feature 3, residual risk 6, through {@code tmdbStudioIds} / {@code tmdbNetworkIds}: the TMDB
	 * id of a visible-flagged studio that only a hidden entry carries (or a network only a trashed entry carries) links
	 * that row with its existing spelling, not TMDB's; no second row is created.
	 */
	@Test
	void residualRisk6ATmdbStudioOrNetworkOnlyHiddenOrTrashedEntriesCarryKeepsItsSpelling() throws Exception {
		label("studio", SECRET + " warner", false, 174);
		label("network", SECRET + " amc", false, 174);
		created(full, movie(SECRET + " film").known("tmdbId", 949).with("hidden", true)
			.with("tmdbStudioIds", List.of(174)));
		UUID trashed = api.createId(full, breakingBad().with("tmdbNetworkIds", List.of(174)));
		assertThat(api.delete(full, "/api/entries/" + trashed).getStatus()).isEqualTo(204);
		assertThat(read(api.get(normal, "/api/studios"))).as("normal mode doesn't know them").isEmpty();
		assertThat(read(api.get(normal, "/api/networks"))).isEmpty();

		JsonNode heat = created(normal, heat().with("tmdbStudioIds", List.of(174)));
		assertThat(heat.get("studios").findValuesAsString("name")).containsExactly(SECRET + " warner");
		JsonNode bb = created(normal, breakingBad().with("tmdbNetworkIds", List.of(174)));
		assertThat(bb.get("networks").findValuesAsString("name")).containsExactly(SECRET + " amc");
		assertThat(jdbc.queryForObject("select count(*) from studio", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from network", Integer.class)).isEqualTo(1);
	}

	/**
	 * The comparison screen (Feature 12 → "Screens"): {@code studio} / {@code network} differ when TMDB has candidates
	 * and the entry's visible list is empty or has one that is none of them (by TMDB id, else by name ignoring case).
	 */
	@Test
	void theComparisonScreenListsStudiosAndNetworksLikeDirectors() throws Exception {
		UUID none = api.createId(normal, breakingBad());
		JsonNode d = diff(normal, none);
		assertThat(d.get("differing").toString()).contains("\"studio\"").contains("\"network\"");
		assertThat(d.get("current").get("studios")).isEmpty();
		assertThat(d.get("tmdb").get("studios").findValuesAsString("name")).containsExactly("Sony Pictures Television",
				"High Bridge Productions", "Gran Via Productions");
		assertThat(d.get("tmdb").get("networks").toString()).isEqualTo("[{\"tmdbId\":174,\"name\":\"AMC\"}]");

		// one of TMDB's (by id) and a name typed like another (ignoring case): no difference
		UUID some = api.createId(normal, breakingBad().with("tmdbStudioIds", List.of(33742))
			.known("studio", List.of("gran via productions"))
			.with("tmdbNetworkIds", List.of(174)));
		assertThat(diff(normal, some).get("differing").toString()).doesNotContain("studio").doesNotContain("network");
		// someone else as well: differs; the current side lists the entry's by name, a typed one without an id
		api.update(normal, some, body().known("studio", List.of("Gran Via Productions", "Someone Else"))
			.with("tmdbStudioIds", List.of(33742)));
		d = diff(normal, some);
		assertThat(d.get("differing").toString()).contains("\"studio\"").doesNotContain("network");
		assertThat(d.get("current").get("studios").toString()).isEqualTo("[{\"name\":\"gran via productions\"},"
				+ "{\"tmdbId\":33742,\"name\":\"High Bridge Productions\"},{\"name\":\"Someone Else\"}]");
		assertThat(d.get("current").has("networks")).isFalse();
		// taking it over replaces the list with the ticked ones
		JsonNode taken = read(api.update(normal, some, body().with("tmdbStudioIds", List.of(11073, 33742))));
		assertThat(taken.get("studios").findValuesAsString("name")).containsExactly("High Bridge Productions",
				"Sony Pictures Television");
		assertThat(diff(normal, some).get("differing").toString()).doesNotContain("studio");

		// a movie: no network row; TMDB with no studios never differs
		UUID own = api.createId(normal, movie("Own").known("tmdbId", 990101).known("studio", List.of("Mine")));
		assertThat(diff(normal, own).get("differing").toString()).doesNotContain("studio");
		assertThat(diff(normal, api.createId(normal, heat())).get("tmdb").has("networks")).isFalse();
	}

}
