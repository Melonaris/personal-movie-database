package com.pmdb;

import org.springframework.boot.SpringApplication;

/**
 * {@code ./mvnw -Pdemo spring-boot:test-run}: the app against a throwaway Testcontainers database and the TMDB fixtures
 * (WireMock, see {@link TmdbWireMockConfiguration}), with the login page {@code /dev/login} of that profile (the app
 * itself has none, so without the profile the run stops). With {@code TMDB_LIVE_TEST=true} it uses
 * the real TMDB instead ({@link TmdbLiveConfiguration}; token from {@code TMDB_API_KEY} or {@code backend/.env}).
 */
public class TestBackendApplication {

	public static void main(String[] args) {
		if (TestBackendApplication.class.getClassLoader().getResource(TestSupplement.SSO_PROPERTIES) == null) {
			throw new IllegalStateException("Run it with -Pdemo: only that build has a login page (docs/commands.md).");
		}
		System.setProperty("spring.config.additional-location", "classpath:/" + TestSupplement.SSO_PROPERTIES);
		System.setProperty(TestcontainersConfiguration.JWKS_URI, "http://localhost:8080/dev/jwks.json");
		Class<?> tmdb = "true".equals(System.getenv(TmdbLive.FLAG)) ? TmdbLiveConfiguration.class
				: TmdbWireMockConfiguration.class;
		SpringApplication.from(BackendApplication::main).with(TestcontainersConfiguration.class, tmdb).run(args);
	}

}
