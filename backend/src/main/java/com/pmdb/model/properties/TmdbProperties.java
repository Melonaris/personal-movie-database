package com.pmdb.model.properties;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * TMDB access. {@code apiKey} is TMDB's "API Read Access Token" (a JWT), sent as {@code Authorization: Bearer}; it
 * never goes into a URL, never reaches the browser and is never logged. (The shorter v3 "API Key" is not supported:
 * TMDB answers 401 and the app reports "TMDB rejected the API key".) Without a key the app still runs:
 * every TMDB call answers "TMDB is not configured" and entries can be added by hand.
 */
@ConfigurationProperties(prefix = "app.tmdb")
public record TmdbProperties(String apiKey, @DefaultValue("https://api.themoviedb.org/3") String baseUrl,
		@DefaultValue("en-US") String language, @DefaultValue("5s") Duration connectTimeout,
		@DefaultValue("10s") Duration readTimeout) {

	public boolean configured() {
		return apiKey != null && !apiKey.isBlank();
	}

	@Override
	public String toString() {
		return "TmdbProperties[baseUrl=" + baseUrl + ", language=" + language + ", apiKey="
				+ (configured() ? "redacted" : "not set") + "]";
	}

}
