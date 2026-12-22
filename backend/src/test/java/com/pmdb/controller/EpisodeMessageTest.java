package com.pmdb.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Request;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.model.properties.NotifyProperties;
import com.pmdb.security.AuthTestSupport;
import com.pmdb.service.EpisodeCheckService;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The messages about new episodes (step 35, plan.md → Feature 26), against a WireMock notification service. */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class EpisodeMessageTest {

	static final int ID = 880011;

	static final int OTHER = 880012;

	static final String KEY = "test-only-notify-key";

	static final LocalDate YESTERDAY = LocalDate.now().minusDays(1);

	static final LocalDate NEXT_WEEK = LocalDate.now().plusDays(7);

	static final WireMockServer NOTIFY = new WireMockServer(options().dynamicPort());

	static final JsonMapper JSON = JsonMapper.builder().build();

	@DynamicPropertySource
	static void notifyService(DynamicPropertyRegistry registry) {
		NOTIFY.start();
		registry.add("app.notify.url", () -> NOTIFY.baseUrl() + "/intake/messages");
		registry.add("app.notify.key", () -> KEY);
	}

	@AfterAll
	static void stop() {
		NOTIFY.stop();
	}

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	WireMockServer tmdb;

	@Autowired
	EpisodeCheckService check;

	EntryApi api;

	Cookie normal;

	Cookie full;

	@BeforeEach
	void setUp() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);
		NOTIFY.resetAll();
		answer(201);
	}

	@AfterEach
	void tearDown() {
		TestData.wipe(jdbc);
		tmdb.resetToDefaultMappings();
	}

	private static void answer(int status) {
		NOTIFY.stubFor(post(anyUrl()).willReturn(aResponse().withStatus(status)));
	}

	/** The requests since the last call, oldest first. */
	private static List<Request> requests() {
		List<Request> all = NOTIFY.getAllServeEvents().stream().map(ServeEvent::getRequest).map(Request.class::cast).toList();
		NOTIFY.resetRequests();
		return all.reversed();
	}

	private static List<JsonNode> messages() {
		return requests().stream().map(r -> JSON.readTree(r.getBodyAsString())).toList();
	}

	/** A running series with season 1 out up to episode {@code released}, already checked once. */
	private UUID checked(Cookie session, String title, int tmdbId, int released) throws Exception {
		new TmdbSeriesStub(tmdbId).releasedSeason(1, released).publish(tmdb);
		EntryApi.Body body = series(title).known("tmdbId", tmdbId).known("seriesStatus", "RETURNING");
		UUID id = api.createId(session, session == full ? body.with("hidden", true) : body);
		check.run();
		return id;
	}

	private int unsent() {
		return jdbc.queryForObject("select count(*) from episode_release where sent_at is null", Integer.class);
	}

	@Test
	void aNewEpisodeSendsExactlyTheMessageTheServiceTakes() throws Exception {
		UUID id = checked(normal, "Yellowjackets", ID, 4);
		assertThat(requests()).as("the first check is the correction: no message").isEmpty();
		assertThat(jdbc.queryForObject("select count(*) from episode_release", Integer.class)).isZero();

		new TmdbSeriesStub(ID).releasedSeason(1, 5).season(2, NEXT_WEEK).publish(tmdb);
		check.run();
		List<Request> requests = requests();
		assertThat(requests).hasSize(1);
		Request request = requests.getFirst();
		assertThat(request.getUrl()).isEqualTo("/intake/messages");
		assertThat(request.getHeader("Authorization")).isEqualTo("Bearer " + KEY);
		assertThat(request.getHeader("Content-Type")).startsWith("application/json");
		assertThat(JSON.readTree(request.getBodyAsString())).isEqualTo(JSON.readTree("""
				{"sender": "pmdb", "key": "series-%s", "type": "progress", "visibility": "public",
				 "state": "released", "title": "Yellowjackets: S1 E5 is out", "data": {"season": 1, "episode": 5}}
				""".formatted(id)));

		check.run();
		assertThat(requests()).as("sent once").isEmpty();
		assertThat(unsent()).isZero();
	}

	@Test
	void eachSeriesHasItsOwnKeyAndOneMessageForAllItsEpisodes() throws Exception {
		UUID one = checked(normal, "One", ID, 9);
		UUID two = checked(normal, "Two", OTHER, 1);
		new TmdbSeriesStub(ID).releasedSeason(1, 10).season(2, YESTERDAY, YESTERDAY, YESTERDAY, NEXT_WEEK).publish(tmdb);
		new TmdbSeriesStub(OTHER).releasedSeason(1, 4).publish(tmdb);
		check.run();
		assertThat(messages()).extracting(m -> m.get("key").asString() + "|" + m.get("title").asString() + "|" + m.get("data"))
			.containsExactlyInAnyOrder("series-" + one + "|One: S1 E10 – S2 E3 are out|{\"season\":2,\"episode\":3}",
					"series-" + two + "|Two: S1 E2–E4 are out|{\"season\":1,\"episode\":4}");
	}

	@Test
	void aHiddenSeriesIsPrivateAlsoWhenHiddenAfterTheReleaseWasRecorded() throws Exception {
		checked(full, "Secret show", ID, 1);
		UUID later = checked(normal, "Later secret", OTHER, 1);
		new TmdbSeriesStub(ID).releasedSeason(1, 2).publish(tmdb);
		new TmdbSeriesStub(OTHER).releasedSeason(1, 2).publish(tmdb);
		answer(500);
		check.run();
		assertThat(messages()).extracting(m -> m.get("title").asString() + "|" + m.get("visibility").asString())
			.containsExactlyInAnyOrder("Secret show: S1 E2 is out|private", "Later secret: S1 E2 is out|public");

		api.update(full, later, body().with("hidden", true));
		answer(201);
		check.run();
		assertThat(messages()).hasSize(2)
			.allSatisfy(m -> assertThat(m.get("visibility").asString()).isEqualTo("private"));
	}

	@Test
	void aTrashedSeriesSendsNothing() throws Exception {
		UUID id = checked(normal, "Gone", ID, 1);
		new TmdbSeriesStub(ID).releasedSeason(1, 2).publish(tmdb);
		answer(500);
		check.run();
		assertThat(requests()).hasSize(1);
		jdbc.update("update entry set deleted_at = now() where id = ?", id);
		answer(201);
		check.run();
		assertThat(requests()).isEmpty();
		assertThat(unsent()).isEqualTo(1);
	}

	@Test
	void whatFailedIsSentWithTheNextNewsAndStopsNoOther(CapturedOutput output) throws Exception {
		UUID id = checked(normal, "Retry me", ID, 1);
		checked(normal, "Fine", OTHER, 1);
		new TmdbSeriesStub(ID).releasedSeason(1, 2).publish(tmdb);
		new TmdbSeriesStub(OTHER).releasedSeason(1, 2).publish(tmdb);
		NOTIFY.stubFor(post(urlEqualTo("/intake/messages")).atPriority(1)
			.withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.containing("Retry me"))
			.willReturn(aResponse().withStatus(429)));
		check.run();
		assertThat(requests()).hasSize(2);
		assertThat(unsent()).as("only the refused one").isEqualTo(1);

		NOTIFY.resetMappings();
		answer(200); // e.g. a login page in front of it: not taken
		check.run();
		assertThat(requests()).hasSize(1);
		assertThat(unsent()).isEqualTo(1);

		answer(201);
		new TmdbSeriesStub(ID).releasedSeason(1, 3).publish(tmdb);
		check.run();
		assertThat(messages()).extracting(m -> m.get("title").asString()).containsExactly("Retry me: S1 E2–E3 are out");
		assertThat(unsent()).isZero();
		assertThat(output.getAll()).contains("Episode messages: 1 sent").doesNotContain("Retry me", KEY, id.toString());
	}

	@Test
	void withoutTheAddressOrTheKeyItIsNotConfigured() {
		assertThat(new NotifyProperties("http://notify/intake/messages", " ", null, null).configured()).isFalse();
		assertThat(new NotifyProperties(null, KEY, null, null).configured()).isFalse();
		NotifyProperties both = new NotifyProperties("http://notify/intake/messages", KEY, null, null);
		assertThat(both.configured()).isTrue();
		assertThat(both.toString()).doesNotContain(KEY);
	}

	/** Nothing about the check or the messages reaches a session. */
	@Test
	void theApiSaysNothingAboutIt() throws Exception {
		UUID id = checked(normal, "Yellowjackets", ID, 4);
		new TmdbSeriesStub(ID).releasedSeason(1, 5).publish(tmdb);
		check.run();
		for (Cookie session : List.of(normal, full)) {
			for (String answer : List.of(api.entry(session, id).getContentAsString(),
					api.get(session, "/api/export").getContentAsString())) {
				assertThat(answer).contains("Yellowjackets").doesNotContain("checked", "complete", "episodeRelease", "sentAt");
			}
		}
	}

}
