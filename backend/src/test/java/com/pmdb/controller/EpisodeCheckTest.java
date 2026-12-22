package com.pmdb.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.model.properties.EpisodeProperties;
import com.pmdb.security.AuthTestSupport;
import com.pmdb.service.EpisodeCheckService;
import com.pmdb.service.TmdbClient;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/** The daily episode check (step 35, plan.md → Feature 26 "The daily job"), run by hand against made-up TMDB series. */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class EpisodeCheckTest {

	static final int ID = 880001;

	static final int OTHER = 880002;

	static final LocalDate TODAY = LocalDate.now();

	static final LocalDate YESTERDAY = TODAY.minusDays(1);

	static final LocalDate NEXT_WEEK = TODAY.plusDays(7);

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	WireMockServer tmdb;

	@Autowired
	CacheManager caches;

	@Autowired
	EpisodeCheckService check;

	@Autowired
	List<ScheduledTaskHolder> scheduled;

	EntryApi api;

	Cookie normal;

	Cookie full;

	@BeforeEach
	void setUp() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);
		tmdb.resetRequests();
	}

	@AfterEach
	void tearDown() {
		TestData.wipe(jdbc);
		tmdb.resetToDefaultMappings();
	}

	private static Map<String, Integer> season(int number, int episodes) {
		return Map.of("seasonNumber", number, "episodeCount", episodes);
	}

	private UUID returning(int tmdbId, Object... seasons) throws Exception {
		return api.createId(normal, series("Show " + tmdbId).known("tmdbId", tmdbId)
			.known("seriesStatus", "RETURNING")
			.with("seasons", List.of(seasons)));
	}

	/** The stored seasons as {@code number=count}. */
	private List<String> seasons(UUID id) {
		return jdbc.queryForList("select season_number || '=' || episode_count from series_season where entry_id = ?"
				+ " order by season_number", String.class, id);
	}

	private String status(UUID id) {
		return jdbc.queryForObject("select series_status from entry where id = ?", String.class, id);
	}

	private Boolean complete(UUID id) {
		return jdbc.queryForList("select complete from series_check where entry_id = ?", Boolean.class, id)
			.stream()
			.findFirst()
			.orElse(null);
	}

	private int lookups(int tmdbId) {
		int count = tmdb.countRequestsMatching(getRequestedFor(urlPathEqualTo("/3/tv/" + tmdbId)).build()).getCount();
		tmdb.resetRequests();
		return count;
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Which series
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void onlyLiveSeriesWithATmdbIdAreLookedUp() throws Exception {
		api.createId(normal, series("By hand").with("seasons", List.of(season(1, 3))));
		api.createId(normal, movie("Heat").known("tmdbId", ID));
		UUID trashed = returning(ID, season(1, 3));
		jdbc.update("update entry set deleted_at = now() where id = ?", trashed);
		check.run();
		assertThat(tmdb.countRequestsMatching(getRequestedFor(anyUrl()).build()).getCount()).isZero();
		assertThat(jdbc.queryForObject("select count(*) from series_check", Integer.class)).isZero();
	}

	@Test
	void aFinishedSeriesIsCheckedOnceForTheCorrection() throws Exception {
		new TmdbSeriesStub(ID).status("Ended").releasedSeason(1, 5).publish(tmdb);
		UUID id = api.createId(normal, series("Over").known("tmdbId", ID)
			.known("seriesStatus", "ENDED")
			.with("seasons", List.of(season(1, 8))));
		check.run();
		assertThat(seasons(id)).containsExactly("1=5");
		assertThat(complete(id)).isTrue();
		assertThat(lookups(ID)).isPositive();
		check.run();
		assertThat(lookups(ID)).as("finished and complete").isZero();
	}

	@Test
	void aRunningSeriesAndOneWithoutAStatusAreCheckedEveryDay() throws Exception {
		new TmdbSeriesStub(ID).releasedSeason(1, 5).publish(tmdb);
		new TmdbSeriesStub(OTHER).status("Ended").releasedSeason(1, 5).publish(tmdb);
		UUID running = returning(ID);
		UUID unknown = api.createId(normal, series("Unknown").known("tmdbId", OTHER));
		check.run();
		check.run();
		assertThat(tmdb.countRequestsMatching(getRequestedFor(urlPathEqualTo("/3/tv/" + ID)).build()).getCount())
			.isEqualTo(4); // details and seasons, twice
		assertThat(lookups(OTHER)).isEqualTo(4);
		assertThat(complete(running)).isFalse();
		assertThat(status(unknown)).as("marked unknown stays unknown").isNull();
		assertThat(read(api.entry(normal, unknown)).get("fieldStates").get("seriesStatus").asString())
			.isEqualTo("UNKNOWN");
	}

	/** Else the finale could be missed: TMDB may call a series ended before its last episode is out. */
	@Test
	void anEndedSeriesStaysInUntilItsLastDatedEpisodeIsReleased() throws Exception {
		TmdbSeriesStub show = new TmdbSeriesStub(ID).status("Ended").season(1, YESTERDAY, TODAY).publish(tmdb);
		UUID id = returning(ID, season(1, 1));
		check.run();
		assertThat(status(id)).isEqualTo("ENDED");
		assertThat(seasons(id)).containsExactly("1=1");
		assertThat(complete(id)).isFalse();

		show.season(1, YESTERDAY.minusDays(1), YESTERDAY, null).publish(tmdb); // the next day
		check.run();
		assertThat(seasons(id)).containsExactly("1=2");
		assertThat(complete(id)).as("an episode without a date keeps nothing open").isTrue();
		lookups(ID);
		check.run();
		assertThat(lookups(ID)).isZero();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// The first check corrects, later ones only raise
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void theFirstCheckSetsTheReleasedCountsAlsoDownwards() throws Exception {
		new TmdbSeriesStub(ID).releasedSeason(1, 10)
			.season(2, YESTERDAY.minusDays(7), YESTERDAY, TODAY, NEXT_WEEK)
			.season(3, NEXT_WEEK, null)
			.publish(tmdb);
		UUID id = returning(ID, season(0, 4), season(1, 8), season(2, 4), season(3, 2));
		check.run();
		assertThat(seasons(id)).as("a typed season 0 stays").containsExactly("0=4", "1=10", "2=2");
	}

	@Test
	void theCorrectionNeverGoesBelowAWatchthroughsPosition() throws Exception {
		new TmdbSeriesStub(ID).releasedSeason(1, 10).season(2, YESTERDAY, NEXT_WEEK).season(3, NEXT_WEEK).publish(tmdb);
		UUID id = returning(ID, season(1, 12), season(2, 8), season(3, 8));
		jdbc.update("insert into watchthrough (id, entry_id, status, current_season, current_episode)"
				+ " values (?, ?, 'IN_PROGRESS', 2, 3)", UUID.randomUUID(), id);
		jdbc.update("insert into watchthrough (id, entry_id, status, current_season, current_episode)"
				+ " values (?, ?, 'ABANDONED', 1, 5)", UUID.randomUUID(), id);
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'FINISHED')", UUID.randomUUID(), id);
		check.run();
		assertThat(seasons(id)).containsExactly("1=10", "2=3");
	}

	@Test
	void withoutEpisodesOnTmdbTheTypedCountsStay() throws Exception {
		new TmdbSeriesStub(ID).season(1).publish(tmdb);
		UUID id = returning(ID, season(1, 6));
		check.run();
		assertThat(seasons(id)).containsExactly("1=6");
		assertThat(complete(id)).isFalse();
	}

	@Test
	void laterChecksRaiseACountAndAddASeasonButLowerNothing() throws Exception {
		TmdbSeriesStub show = new TmdbSeriesStub(ID).releasedSeason(1, 10).season(2, YESTERDAY, TODAY).publish(tmdb);
		UUID id = returning(ID, season(1, 10), season(2, 1));
		check.run();
		assertThat(seasons(id)).containsExactly("1=10", "2=1");

		// TMDB drops two old episodes, one more is out, a new season starts
		show.releasedSeason(1, 8).season(2, YESTERDAY, YESTERDAY).season(3, YESTERDAY, NEXT_WEEK).publish(tmdb);
		check.run();
		assertThat(seasons(id)).containsExactly("1=10", "2=2", "3=1");
		assertThat(jdbc.queryForObject("select count(*) from episode_release", Integer.class))
			.as("no notification service: nothing is kept for later")
			.isZero();

		// a count typed higher in the meantime stays
		api.update(normal, id, body().with("seasons", List.of(season(1, 10), season(2, 6), season(3, 1))));
		check.run();
		assertThat(seasons(id)).containsExactly("1=10", "2=6", "3=1");
	}

	@Test
	void theStatusFollowsTmdbAndTheEntryCountsAsChangedOnlyWhenSomethingDid() throws Exception {
		TmdbSeriesStub show = new TmdbSeriesStub(ID).releasedSeason(1, 2).publish(tmdb);
		UUID id = returning(ID, season(1, 2));
		String before = read(api.entry(normal, id)).get("updatedAt").asString();
		check.run();
		assertThat(read(api.entry(normal, id)).get("updatedAt").asString()).isEqualTo(before);
		show.status("Canceled").publish(tmdb);
		check.run();
		assertThat(status(id)).isEqualTo("CANCELED");
		assertThat(complete(id)).isTrue();
		assertThat(read(api.entry(normal, id)).get("updatedAt").asString()).isNotEqualTo(before);
	}

	@Test
	void aStatusTmdbDoesNotKnowChangesNothing() throws Exception {
		new TmdbSeriesStub(ID).status("").releasedSeason(1, 2).publish(tmdb);
		UUID id = returning(ID, season(1, 2));
		check.run();
		assertThat(status(id)).isEqualTo("RETURNING");
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Failures, caches, schedule, hidden mode
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void oneFailingSeriesStopsNoOtherAndIsStillCorrectedLater(CapturedOutput output) throws Exception {
		tmdb.stubFor(get(urlPathEqualTo("/3/tv/" + ID)).atPriority(1).willReturn(serverError()));
		new TmdbSeriesStub(OTHER).releasedSeason(1, 3).publish(tmdb);
		UUID failing = returning(ID, season(1, 9));
		UUID unknown = returning(880404, season(1, 9)); // TMDB's 404
		UUID fine = returning(OTHER, season(1, 9));
		check.run();
		assertThat(seasons(fine)).containsExactly("1=3");
		assertThat(seasons(failing)).containsExactly("1=9");
		assertThat(seasons(unknown)).containsExactly("1=9");
		assertThat(complete(failing)).as("not checked").isNull();
		assertThat(output.getAll()).contains("3 series looked up, 1 changed")
			.doesNotContain("Show " + ID, "Show " + OTHER, String.valueOf(ID), String.valueOf(OTHER), failing.toString(),
					fine.toString());

		new TmdbSeriesStub(ID).releasedSeason(1, 4).publish(tmdb);
		check.run();
		assertThat(seasons(failing)).as("the first check that works is the correction").containsExactly("1=4");
	}

	@Test
	void theCheckReadsPastTheCachesAndWarmsNone() throws Exception {
		caches.getCacheNames().forEach(name -> caches.getCache(name).clear());
		TmdbSeriesStub show = new TmdbSeriesStub(ID).releasedSeason(1, 2).publish(tmdb);
		UUID id = returning(ID, season(1, 2));
		check.run();
		assertThat(caches.getCache(TmdbClient.TMDB_SERIES_NORMAL).get(ID)).isNull();
		assertThat(caches.getCache(TmdbClient.TMDB_SERIES_FULL).get(ID)).isNull();
		show.releasedSeason(1, 3).publish(tmdb);
		check.run();
		assertThat(seasons(id)).containsExactly("1=3");
	}

	@Test
	void nothingIsScheduledInTestsAndTheDefaultIsTenOClock() {
		assertThat(scheduled).allSatisfy(h -> assertThat(h.getScheduledTasks()).isEmpty());
		assertThat(new EpisodeProperties(null).cron()).isEqualTo("0 0 10 * * *");
		assertThat(new EpisodeProperties(" ").cron()).isEqualTo("0 0 10 * * *");
		assertThat(new EpisodeProperties("-").cron()).isEqualTo("-");
	}

	/** A hidden series is kept up to date like any other, and normal mode still learns nothing of it. */
	@Test
	void aHiddenSeriesIsUpdatedAndStaysInvisibleInNormalMode() throws Exception {
		new TmdbSeriesStub(ID).releasedSeason(1, 3).publish(tmdb);
		UUID id = api.createId(full, series("Secret show").known("tmdbId", ID)
			.known("seriesStatus", "RETURNING")
			.with("seasons", List.of(season(1, 9)))
			.with("hidden", true));
		check.run();
		assertThat(seasons(id)).containsExactly("1=3");
		assertThat(read(api.entry(full, id)).get("hidden").asBoolean()).isTrue();
		assertThat(api.entry(normal, id).getStatus()).isEqualTo(404);
		JsonNode list = read(api.get(normal, "/api/entries"));
		assertThat(list.toString()).doesNotContain("Secret show", id.toString());
	}

}
