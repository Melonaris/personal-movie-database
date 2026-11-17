package com.pmdb;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.pmdb.config.TmdbProperties;
import java.time.Duration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * A WireMock server that plays TMDB with the fixtures in {@code src/test/resources/wiremock/tmdb}, and TMDB properties
 * pointing at it (with a dummy key). Import it next to {@link TestcontainersConfiguration}; {@code TestBackendApplication}
 * uses it too, so {@code ./mvnw spring-boot:test-run} runs the app against the fixtures.
 * <p>
 * <b>The fixtures are hand-written</b> following TMDB v3's documented response shapes (no API key was available when
 * they were made). Re-record them once a key exists.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TmdbWireMockConfiguration {

	/** The dummy key the app sends to the fixtures; {@code rejected-key} gets a 401. */
	public static final String TEST_KEY = "wiremock-test-key";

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
