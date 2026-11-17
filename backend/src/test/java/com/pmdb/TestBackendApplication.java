package com.pmdb;

import org.springframework.boot.SpringApplication;

/**
 * {@code ./mvnw spring-boot:test-run}: the app against a throwaway Testcontainers database and the TMDB fixtures
 * (WireMock, see {@link TmdbWireMockConfiguration}), with the test passwords.
 */
public class TestBackendApplication {

	public static void main(String[] args) {
		SpringApplication.from(BackendApplication::main).with(TestcontainersConfiguration.class, TmdbWireMockConfiguration.class).run(args);
	}

}
