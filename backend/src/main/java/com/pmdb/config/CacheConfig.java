package com.pmdb.config;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

/**
 * Caches TMDB responses (Caffeine, see {@code spring.cache} in application.yml), so the add flow and the comparison
 * screen don't ask TMDB twice for the same thing.
 * <p>
 * Every kind has <b>one cache per mode</b> ({@code -normal} / {@code -full}), selected by the {@code fullAccess}
 * argument of TmdbClient's methods: an answer cached in full mode never makes the same request faster in normal
 * mode, which would hint at titles handled in full mode (review R7, plan.md Feature 3 "Residual risks"). The cache
 * names are constants on {@code TmdbClient} ({@code TMDB_SEARCH_NORMAL}, ...), so the service layer doesn't depend
 * on config/ (review R26).
 */
@Configuration
@EnableCaching
public class CacheConfig {

}
