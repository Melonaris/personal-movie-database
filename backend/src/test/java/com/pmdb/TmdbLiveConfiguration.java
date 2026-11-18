package com.pmdb;

import com.pmdb.model.properties.TmdbProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * TMDB properties for the <b>real</b> TMDB (token from {@code TMDB_API_KEY} or {@code backend/.env}, see
 * {@link TmdbLive}). Only used by {@code TestBackendApplication} when {@code TMDB_LIVE_TEST=true}:
 *
 * <pre>
 * TMDB_LIVE_TEST=true ./mvnw spring-boot:test-run
 * </pre>
 *
 * runs the app against a throwaway Testcontainers database, with the test passwords, and the real TMDB.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TmdbLiveConfiguration {

	@Bean
	@Primary
	TmdbProperties tmdbLiveProperties() {
		return TmdbLive.properties();
	}

}
