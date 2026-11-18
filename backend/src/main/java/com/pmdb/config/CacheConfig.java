package com.pmdb.config;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

/**
 * Caches TMDB responses (Caffeine, see {@code spring.cache} in application.yml), so the add flow and the comparison
 * screen don't ask TMDB twice for the same thing.
 * <p>
 * Every kind has <b>one cache per mode</b> ({@code -normal} / {@code -full}), selected by the {@code fullAccess}
 * argument of TmdbClient's methods: an answer cached in full mode never makes the same request faster in normal
 * mode, which would hint at titles handled in full mode (review R7, plan.md Feature 3 "Residual risks").
 */
@Configuration
@EnableCaching
public class CacheConfig {

	public static final String TMDB_SEARCH_NORMAL = "tmdb-search-normal";

	public static final String TMDB_SEARCH_FULL = "tmdb-search-full";

	public static final String TMDB_MOVIE_NORMAL = "tmdb-movie-normal";

	public static final String TMDB_MOVIE_FULL = "tmdb-movie-full";

	public static final String TMDB_SERIES_NORMAL = "tmdb-series-normal";

	public static final String TMDB_SERIES_FULL = "tmdb-series-full";

}
