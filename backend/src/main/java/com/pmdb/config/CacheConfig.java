package com.pmdb.config;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

/**
 * Caches TMDB responses (Caffeine, see {@code spring.cache} in application.yml), so the add flow and the comparison
 * screen don't ask TMDB twice for the same thing.
 */
@Configuration
@EnableCaching
public class CacheConfig {

	public static final String TMDB_SEARCH = "tmdb-search";

	public static final String TMDB_MOVIE = "tmdb-movie";

	public static final String TMDB_SERIES = "tmdb-series";

}
