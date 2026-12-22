package com.pmdb;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.pmdb.model.properties.TmdbProperties;
import java.time.Duration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * A WireMock server that plays TMDB with the fixtures in {@code src/test/resources/wiremock/tmdb}, and TMDB properties
 * pointing at it (with a dummy key). Import it next to {@link TestcontainersConfiguration}; {@code TestBackendApplication}
 * uses it too, so {@code ./mvnw spring-boot:test-run} runs the app against the fixtures.
 * <p>
 * The fixtures are <b>recorded</b> TMDB responses ({@code __files/recorded/}, bodies only, no headers), plus edge cases
 * derived from them ({@code __files/edge/}) and WireMock settings for a 5xx, a dropped connection and a timeout
 * ({@code mappings/edge-*}). Every stub matches {@code Authorization: Bearer .+}, never a literal token. Re-record with
 * {@link TmdbFixtureRecorder}; {@code FixtureSecretsTest} makes sure no token ever lands in the folder.
 * <p>
 * Details are recorded with their cast, as {@code TmdbClient} asks ({@code append_to_response=credits} /
 * {@code aggregate_credits}; the stubs require the parameter, step 13): movies 949 (Heat), 120 (The Fellowship of the
 * Ring), 935 (Dr. Strangelove: Peter Sellers' three characters in one "A / B / C" text), 862 (Toy Story: voice roles,
 * also "Shark / Rocky Gibraltar (voice)"), tv 1396 (Breaking Bad; a cast member TMDB flags {@code adult}), 100088 (The
 * Last of Us), 61617 (Over the Garden Wall: an animated series with episode counts and actors in several roles).
 * <p>
 * Ids with a special answer: movie {@code 550000} (TMDB knows nothing but the title, no cast), tv {@code 990001} (no
 * season data), tv {@code 990002} (an announced season without episodes), movie {@code 990200} (Dr. Strangelove with
 * Peter Sellers as two credits, TMDB's other form of one actor in several roles), movie {@code 999500} (500),
 * {@code 999502} (connection reset), {@code 999504} (3 s delay); any other id is TMDB's 404.
 * <p>
 * Adult content (step 10) is never recorded: these fixtures are <b>derived</b> from the recordings (a copy of Heat or
 * Breaking Bad with a made-up title, no poster, the flag set): movie {@code 990100} "Fake Adult Test Movie"
 * ({@code adult}), movie {@code 990101} "Fake Softcore Test Movie" ({@code softcore}), tv {@code 990110} "Fake Adult
 * Test Series" ({@code adult}). The search "fake adult" is keyed on {@code include_adult}: movies {@code true} → 990100
 * and 990101, {@code false} → 990101 only; tv answers 990110 for both values, as if TMDB ignored the flag.
 * <p>
 * To derive such a fixture by hand: copy the recorded file ({@code recorded/movie-949.json} or the tv one), change
 * {@code id}, {@code title} / {@code name} and {@code original_title} / {@code original_name}, set the flag
 * ({@code adult} and / or {@code softcore}) to {@code true}, drop {@code poster_path}, save it under
 * {@code __files/edge/}, add a mapping for the id, and update the search mapping keyed on {@code include_adult}
 * ({@code mappings/edge-*}). The opt-in {@code TmdbLiveTest.tmdbStillSendsTheAdultAndSoftcoreFlags} tells when TMDB
 * stops sending the flags these copies rely on.
 * <p>
 * Running series (step 35) are made by hand from the recorded bodies' shape: tv {@code 990201} "Fake Airing Test Series"
 * (season 2 with 3 of 6 episodes out, one of them without a date, the next in 2099; season 3 announced), {@code 990202}
 * (22 seasons, so two season requests) and {@code 990203} (the same, the second season request answers 500). Their
 * {@code *-seasons-<n>} stubs answer {@code append_to_response=season/1,...}.
 * <p>
 * Recommendations (step 33) are <b>derived</b> too, never recorded: {@code edge/recommendations-movie-949.json} is a
 * page made of recorded search results (Heat's and three of The Lord of the Rings'), the adult 990100 first, Heat (949)
 * itself fourth and a made-up "Fake Recommendation Test Movie" with id 4242 (no poster) third, 25 results so the
 * service's cap of 20 shows; {@code edge/recommendations-tv-1396.json} is The Last of Us, the adult tv 990110,
 * Breaking Bad itself and the rest of the two tv searches. {@code /3/movie/999500/recommendations} answers 500; any
 * other recommendations path is TMDB's 404.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TmdbWireMockConfiguration {

	/** The dummy token the app sends to the fixtures. */
	public static final String TEST_KEY = "wiremock-test-token";

	/** A token the fixtures reject with TMDB's 401. */
	public static final String REJECTED_KEY = "rejected-token";

	public static WireMockServer startServer() {
		WireMockServer server = new WireMockServer(options().dynamicPort().usingFilesUnderClasspath("wiremock/tmdb"));
		server.start();
		return server;
	}

	public static TmdbProperties properties(WireMockServer server, String key) {
		return new TmdbProperties(key, server.baseUrl() + "/3", "en-US", Duration.ofSeconds(2), Duration.ofSeconds(5));
	}

	@Bean(destroyMethod = "stop")
	WireMockServer tmdbWireMock() {
		return startServer();
	}

	@Bean
	@Primary
	TmdbProperties tmdbTestProperties(WireMockServer tmdbWireMock) {
		return properties(tmdbWireMock, TEST_KEY);
	}

}
