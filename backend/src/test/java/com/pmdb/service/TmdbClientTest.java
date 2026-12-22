package com.pmdb.service;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.exception.NotFoundException;
import com.pmdb.exception.TmdbUnavailableException;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.properties.TmdbProperties;
import com.pmdb.model.tmdb.TmdbMovie;
import com.pmdb.model.tmdb.TmdbSearchPage;
import com.pmdb.model.tmdb.TmdbSeries;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.client.RestClient;

/**
 * TmdbClient against the WireMock fixtures (recorded TMDB responses plus edge cases, see TmdbWireMockConfiguration).
 * No Spring context, no cache.
 */
@ExtendWith(OutputCaptureExtension.class)
class TmdbClientTest {

	static WireMockServer tmdb;

	@BeforeAll
	static void start() {
		tmdb = TmdbWireMockConfiguration.startServer();
	}

	@AfterAll
	static void stop() {
		tmdb.stop();
	}

	static TmdbClient client(String key) {
		return new TmdbClient(TmdbWireMockConfiguration.properties(tmdb, key), RestClient.builder(), TestTmdb.RELEASED, TestTmdb.JSON);
	}

	@Test
	void readsMoviesSeriesAndSearchResultsInEnglish() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		TmdbMovie heat = client.movie(false,949);
		assertThat(heat.title()).isEqualTo("Heat");
		assertThat(heat.runtime()).isEqualTo(170);
		assertThat(heat.genres()).extracting("name").containsExactly("Crime", "Drama", "Action");

		TmdbSeries bb = client.series(false,1396);
		assertThat(bb.name()).isEqualTo("Breaking Bad");
		assertThat(bb.status()).isEqualTo("Ended");
		assertThat(bb.seasons()).hasSize(6); // incl. the specials

		TmdbSearchPage page = client.search(false, EntryType.MOVIE, "Heat");
		assertThat(page.results()).hasSize(20);
		assertThat(page.results().getFirst().id()).isEqualTo(949);
		assertThat(client.search(false, EntryType.SERIES, "breaking bad").results().getFirst().name())
			.isEqualTo("Breaking Bad");
		assertThat(client.search(false, EntryType.MOVIE, "nothing like this").results()).isEmpty();

		tmdb.verify(getRequestedFor(urlPathEqualTo("/3/movie/949")).withQueryParam("language", equalTo("en-US")));
	}

	/**
	 * Step 10: only full mode asks TMDB for adult titles; normal mode drops any TMDB still sends (the tv fixture
	 * answers both values of {@code include_adult} with an adult title). Fixtures derived from recordings, see
	 * {@code TmdbWireMockConfiguration}.
	 */
	@Test
	void onlyFullModeSearchesIncludeAdultTitles() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		tmdb.resetRequests();
		assertThat(client.search(false, EntryType.MOVIE, "fake adult").results()).extracting("id")
			.containsExactly(990101);
		assertThat(client.search(false, EntryType.SERIES, "fake adult").results()).isEmpty();
		tmdb.verify(2, getRequestedFor(urlPathMatching("/3/search/(movie|tv)")));
		tmdb.verify(0, getRequestedFor(urlPathMatching("/3/search/.*")).withQueryParam("include_adult", equalTo("true")));

		assertThat(client.search(true, EntryType.MOVIE, "fake adult").results()).extracting("id")
			.containsExactly(990100, 990101);
		assertThat(client.search(true, EntryType.SERIES, "fake adult").results()).extracting("id")
			.containsExactly(990110);
		tmdb.verify(2, getRequestedFor(urlPathMatching("/3/search/(movie|tv)")).withQueryParam("include_adult",
				equalTo("true")));
		tmdb.verify(2, getRequestedFor(urlPathMatching("/3/search/(movie|tv)")).withQueryParam("include_adult",
				equalTo("false")));
	}

	/**
	 * Step 13: the cast comes with the details request ({@code append_to_response}), so one title is one TMDB request
	 * per call, never a second one for the credits. (The per-mode caches: TmdbApiTest.)
	 */
	@Test
	void theCastTheVideosAndTheKeywordsAreAppendedToTheOneDetailsRequest() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		tmdb.resetRequests();
		assertThat(client.movie(false, 935).credits().cast()).hasSize(22);
		assertThat(client.series(false, 61617).aggregateCredits().cast()).hasSize(28);
		// step 16: and the videos, in English or without a language; step 34: and the keywords
		tmdb.verify(1, getRequestedFor(urlPathEqualTo("/3/movie/935")).withQueryParam("append_to_response",
				equalTo("credits,videos,keywords")).withQueryParam("include_video_language", equalTo("en,null")));
		tmdb.verify(1, getRequestedFor(urlPathEqualTo("/3/tv/61617")).withQueryParam("append_to_response",
				equalTo("aggregate_credits,videos,keywords")).withQueryParam("include_video_language", equalTo("en,null")));
		assertThat(tmdb.getAllServeEvents()).hasSize(2);
	}

	/** Step 35: a finished series needs no second request, its details prove that everything is out. */
	@Test
	void noSecondRequestWhenTheDetailsProveThatEverythingIsReleased() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		tmdb.resetRequests();
		assertThat(client.series(false, 1396).seasons()).allSatisfy(s -> assertThat(s.episodes()).isNull());
		assertThat(client.series(false, 990002).seasons()).as("a season announced without episodes").hasSize(3);
		assertThat(tmdb.getAllServeEvents()).hasSize(2);
	}

	/** Step 35: otherwise the seasons that have episodes are appended to one more request, without the specials. */
	@Test
	void theEpisodesOfARunningSeriesComeFromTheAppendedSeasons() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		tmdb.resetRequests();
		TmdbSeries s = client.series(false, 990201);
		assertThat(s.aggregateCredits()).as("the fixture has none").isNull();
		assertThat(s.seasons()).extracting(x -> x.episodes() == null ? null : x.episodes().size())
			.containsExactly(null, 3, 6, 2, null);
		assertThat(s.seasons().get(2).episodes().get(1).airDate()).isNull();
		tmdb.verify(1, getRequestedFor(urlPathEqualTo("/3/tv/990201")).withQueryParam("append_to_response",
				equalTo("season/1,season/2,season/3")).withQueryParam("language", equalTo("en-US")));
		assertThat(tmdb.getAllServeEvents()).hasSize(2);
	}

	/** Step 35: TMDB appends at most 20 per request. */
	@Test
	void moreThanTwentySeasonsAreReadInMoreRequests() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		tmdb.resetRequests();
		TmdbSeries s = client.series(false, 990202);
		assertThat(s.seasons()).hasSize(22).allSatisfy(x -> assertThat(x.episodes()).hasSize(x.episodeCount()));
		assertThat(tmdb.getAllServeEvents()).hasSize(3);
	}

	/** Step 35: a half count is never used: one failed or missing season fails the lookup. */
	@Test
	void aFailedSeasonRequestFailsTheWholeLookup() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		assertThatThrownBy(() -> client.series(false, 990203)).isInstanceOf(TmdbUnavailableException.class);
		var broken = tmdb.stubFor(get(urlPathEqualTo("/3/tv/990201")).atPriority(1)
			.withQueryParam("append_to_response", equalTo("season/1,season/2,season/3"))
			.willReturn(okJson("{\"id\": 990201, \"season/1\": {\"episodes\": []}, \"season/3\": {\"episodes\": []}}")));
		try {
			assertThatThrownBy(() -> client.series(false, 990201)).as("season 2 is missing")
				.isInstanceOf(TmdbUnavailableException.class);
		}
		finally {
			tmdb.removeStub(broken);
		}
	}

	@Test
	void theTokenIsSentAsABearerHeaderNeverInTheUrl() {
		tmdb.resetRequests();
		client(TmdbWireMockConfiguration.TEST_KEY).movie(false,120);
		tmdb.verify(getRequestedFor(urlPathEqualTo("/3/movie/120"))
			.withHeader("Authorization", equalTo("Bearer " + TmdbWireMockConfiguration.TEST_KEY))
			.withoutQueryParam("api_key"));
		assertThat(tmdb.getAllServeEvents()).allSatisfy(
				e -> assertThat(e.getRequest().getUrl()).doesNotContain(TmdbWireMockConfiguration.TEST_KEY));
		TmdbProperties properties = TmdbWireMockConfiguration.properties(tmdb, TmdbWireMockConfiguration.TEST_KEY);
		assertThat(properties.toString()).doesNotContain(TmdbWireMockConfiguration.TEST_KEY);
	}

	/** Step 10: in normal mode an adult title is an id TMDB doesn't know; full mode reads it with its flags. */
	@Test
	void inNormalModeAnAdultTitleIsNotFound() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		assertThatThrownBy(() -> client.movie(false, 990100)).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> client.series(false, 990110)).isInstanceOf(NotFoundException.class);
		assertThat(client.movie(true, 990100).adult()).isTrue();
		assertThat(client.series(true, 990110).adult()).isTrue();
		TmdbMovie softcore = client.movie(false, 990101);
		assertThat(softcore.softcore()).isTrue();
		assertThat(softcore.adult()).isFalse();
		assertThat(client.movie(false, 949).softcore()).as("recorded responses carry the flag").isFalse();
	}

	@Test
	void anIdTmdbDoesNotKnowIsNotFound() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		assertThatThrownBy(() -> client.movie(false,1)).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> client.series(false,1)).isInstanceOf(NotFoundException.class);
	}

	@Test
	void withoutAKeyNothingIsSentAndTheAnswerSaysSo() {
		int before = tmdb.getAllServeEvents().size();
		assertThatThrownBy(() -> client("").search(false, EntryType.MOVIE, "Heat")).isInstanceOf(TmdbUnavailableException.class)
			.hasMessageContaining("not configured");
		assertThatThrownBy(() -> client(null).movie(false,949)).isInstanceOf(TmdbUnavailableException.class);
		assertThat(tmdb.getAllServeEvents()).hasSize(before);
		assertThat(client(" ").configured()).isFalse();
	}

	@Test
	void aRejectedKeyIsReportedWithoutTheKey(CapturedOutput output) {
		assertThatThrownBy(() -> client(TmdbWireMockConfiguration.REJECTED_KEY).movie(false,949))
			.isInstanceOf(TmdbUnavailableException.class)
			.hasMessage("TMDB rejected the API key");
		assertThat(output.getAll()).doesNotContain(TmdbWireMockConfiguration.REJECTED_KEY);
	}

	@Test
	void aServerErrorIsReportedWithItsStatusOnly(CapturedOutput output) {
		assertThatThrownBy(() -> client(TmdbWireMockConfiguration.TEST_KEY).movie(false,999500))
			.isInstanceOf(TmdbUnavailableException.class)
			.hasMessage("TMDB answered with an error (500)");
		assertThat(output.getAll()).doesNotContain(TmdbWireMockConfiguration.TEST_KEY).doesNotContain("999500");
	}

	@Test
	void aDroppedConnectionOrATimeoutIsReportedAsNotReachable(CapturedOutput output) {
		TmdbProperties impatient = new TmdbProperties(TmdbWireMockConfiguration.TEST_KEY, tmdb.baseUrl() + "/3",
				"en-US", Duration.ofMillis(500), Duration.ofMillis(500));
		TmdbClient client = new TmdbClient(impatient, RestClient.builder(), TestTmdb.RELEASED, TestTmdb.JSON);
		assertThatThrownBy(() -> client.movie(false,999502)).isInstanceOf(TmdbUnavailableException.class)
			.hasMessage("TMDB is not reachable right now");
		assertThatThrownBy(() -> client.movie(false,999504)).isInstanceOf(TmdbUnavailableException.class)
			.hasMessage("TMDB is not reachable right now");
		assertThat(output.getAll()).doesNotContain(TmdbWireMockConfiguration.TEST_KEY).doesNotContain("/3/movie");
	}

	@Test
	void anUnreachableTmdbIsReportedWithoutTheUrlOrKey(CapturedOutput output) {
		TmdbProperties down = new TmdbProperties("secret-key-123", "http://localhost:1/3", "en-US",
				Duration.ofMillis(500), Duration.ofMillis(500));
		assertThatThrownBy(() -> new TmdbClient(down, RestClient.builder(), TestTmdb.RELEASED, TestTmdb.JSON).movie(false,949))
			.isInstanceOf(TmdbUnavailableException.class)
			.hasMessage("TMDB is not reachable right now");
		assertThat(output.getAll()).doesNotContain("secret-key-123").doesNotContain("localhost:1");
	}

	/**
	 * Step 33: TMDB's recommendations, first page, in TMDB's order (the derived fixtures of movie 949 and tv 1396, see
	 * TmdbWireMockConfiguration). Normal mode drops the titles TMDB flags {@code adult}, full mode keeps them; the
	 * client neither drops the title's own id nor caps the page (the service does).
	 */
	@Test
	void recommendationsDropAdultTitlesOnlyInNormalMode() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		tmdb.resetRequests();
		TmdbSearchPage normal = client.recommendations(false, EntryType.MOVIE, 949);
		assertThat(normal.results()).extracting("id").doesNotContain(990100).startsWith(136795, 4242, 949).hasSize(24);
		TmdbSearchPage full = client.recommendations(true, EntryType.MOVIE, 949);
		assertThat(full.results()).extracting("id").startsWith(990100, 136795, 4242, 949).hasSize(25);
		tmdb.verify(2, getRequestedFor(urlPathEqualTo("/3/movie/949/recommendations"))
			.withQueryParam("language", equalTo("en-US")));

		assertThat(client.recommendations(false, EntryType.SERIES, 1396).results()).extracting("id")
			.containsExactly(100088, 1396, 337563, 232533, 326283, 302540, 62141);
		assertThat(client.recommendations(true, EntryType.SERIES, 1396).results()).extracting("id")
			.startsWith(100088, 990110);
		assertThat(client.recommendations(false, EntryType.SERIES, 1396).results().getFirst().name())
			.isEqualTo("The Last of Us");
		tmdb.verify(3, getRequestedFor(urlPathEqualTo("/3/tv/1396/recommendations")));
	}

	@Test
	void recommendationsOfAnUnknownIdAreNotFoundAndAnOutageIsUnavailable() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		assertThatThrownBy(() -> client.recommendations(false, EntryType.MOVIE, 1)).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> client.recommendations(true, EntryType.SERIES, 1)).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> client.recommendations(false, EntryType.MOVIE, 999500))
			.isInstanceOf(TmdbUnavailableException.class)
			.hasMessage("TMDB answered with an error (500)");
		assertThatThrownBy(() -> client(null).recommendations(false, EntryType.MOVIE, 949))
			.isInstanceOf(TmdbUnavailableException.class);
	}

}
