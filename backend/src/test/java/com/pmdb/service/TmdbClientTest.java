package com.pmdb.service;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.config.TmdbProperties;
import com.pmdb.exception.NotFoundException;
import com.pmdb.exception.TmdbUnavailableException;
import com.pmdb.model.enums.EntryType;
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

/** TmdbClient against the WireMock fixtures (hand-written TMDB v3 responses). No Spring context, no cache. */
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
		return new TmdbClient(TmdbWireMockConfiguration.properties(tmdb, key), RestClient.builder());
	}

	@Test
	void readsMoviesSeriesAndSearchResultsInEnglish() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		TmdbMovie heat = client.movie(949);
		assertThat(heat.title()).isEqualTo("Heat");
		assertThat(heat.runtime()).isEqualTo(170);
		assertThat(heat.genres()).extracting("name").containsExactly("Action", "Crime", "Drama", "Thriller");

		TmdbSeries bb = client.series(1396);
		assertThat(bb.name()).isEqualTo("Breaking Bad");
		assertThat(bb.status()).isEqualTo("Ended");
		assertThat(bb.seasons()).hasSize(6);

		TmdbSearchPage page = client.search(EntryType.MOVIE, "Heat");
		assertThat(page.results()).extracting("id").containsExactly(949, 47088, 550000);
		assertThat(client.search(EntryType.SERIES, "breaking bad").results()).extracting("name")
			.containsExactly("Breaking Bad");
		assertThat(client.search(EntryType.MOVIE, "nothing like this").results()).isEmpty();

		tmdb.verify(getRequestedFor(urlPathEqualTo("/3/movie/949")).withQueryParam("language", equalTo("en-US")));
	}

	@Test
	void anIdTmdbDoesNotKnowIsNotFound() {
		TmdbClient client = client(TmdbWireMockConfiguration.TEST_KEY);
		assertThatThrownBy(() -> client.movie(1)).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> client.series(1)).isInstanceOf(NotFoundException.class);
	}

	@Test
	void withoutAKeyNothingIsSentAndTheAnswerSaysSo() {
		int before = tmdb.getAllServeEvents().size();
		assertThatThrownBy(() -> client("").search(EntryType.MOVIE, "Heat")).isInstanceOf(TmdbUnavailableException.class)
			.hasMessageContaining("not configured");
		assertThatThrownBy(() -> client(null).movie(949)).isInstanceOf(TmdbUnavailableException.class);
		assertThat(tmdb.getAllServeEvents()).hasSize(before);
		assertThat(client(" ").configured()).isFalse();
	}

	@Test
	void aRejectedKeyIsReportedWithoutTheKey(CapturedOutput output) {
		assertThatThrownBy(() -> client("rejected-key").movie(949)).isInstanceOf(TmdbUnavailableException.class)
			.hasMessage("TMDB rejected the API key");
		assertThat(output.getAll()).doesNotContain("rejected-key");
	}

	@Test
	void anUnreachableTmdbIsReportedWithoutTheUrlOrKey(CapturedOutput output) {
		TmdbProperties down = new TmdbProperties("secret-key-123", "http://localhost:1/3", "en-US",
				Duration.ofMillis(500), Duration.ofMillis(500));
		assertThatThrownBy(() -> new TmdbClient(down, RestClient.builder()).movie(949))
			.isInstanceOf(TmdbUnavailableException.class)
			.hasMessage("TMDB is not reachable right now");
		assertThat(output.getAll()).doesNotContain("secret-key-123").doesNotContain("localhost:1");
	}

	@Test
	void aReadAccessTokenIsSentAsABearerHeaderNotInTheUrl() {
		String jwt = "eyJhbGciOiJIUzI1NiJ9.e30.x";
		TmdbProperties token = TmdbWireMockConfiguration.properties(tmdb, jwt);
		assertThat(token.bearerToken()).isTrue();
		assertThat(token.toString()).doesNotContain(jwt);
		// the fixtures expect an api_key parameter, so a bearer-only request gets the 401 stub
		assertThatThrownBy(() -> new TmdbClient(token, RestClient.builder()).movie(949))
			.isInstanceOf(TmdbUnavailableException.class);
		tmdb.verify(getRequestedFor(urlPathEqualTo("/3/movie/949")).withHeader("Authorization", equalTo("Bearer " + jwt))
			.withoutQueryParam("api_key"));
	}

}
