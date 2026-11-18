package com.pmdb;

import org.springframework.boot.SpringApplication;

/**
 * {@code ./mvnw spring-boot:test-run}: the app against a throwaway Testcontainers database and the TMDB fixtures
 * (WireMock, see {@link TmdbWireMockConfiguration}), with the test passwords. With {@code TMDB_LIVE_TEST=true} it uses
 * the real TMDB instead ({@link TmdbLiveConfiguration}; token from {@code TMDB_API_KEY} or {@code backend/.env}).
 */
public class TestBackendApplication {

	public static void main(String[] args) {
		Class<?> tmdb = "true".equals(System.getenv(TmdbLive.FLAG)) ? TmdbLiveConfiguration.class
				: TmdbWireMockConfiguration.class;
		SpringApplication.from(BackendApplication::main).with(TestcontainersConfiguration.class, tmdb).run(args);
	}

}
