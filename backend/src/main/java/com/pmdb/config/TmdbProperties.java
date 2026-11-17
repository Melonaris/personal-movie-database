package com.pmdb.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * TMDB access. {@code apiKey} is either a v3 API key (sent as the {@code api_key} parameter) or a v4 read access token
 * (a JWT, sent as a bearer token). It never reaches the browser and is never logged. Without a key the app still runs:
 * every TMDB call answers "TMDB is not configured" and entries can be added by hand.
 */
@ConfigurationProperties(prefix = "app.tmdb")
public record TmdbProperties(String apiKey, @DefaultValue("https://api.themoviedb.org/3") String baseUrl,
		@DefaultValue("en-US") String language, @DefaultValue("5s") Duration connectTimeout,
		@DefaultValue("10s") Duration readTimeout) {

	public boolean configured() {
		return apiKey != null && !apiKey.isBlank();
	}

	/** v4 read access tokens are JWTs; v3 API keys are 32 hex characters. */
	public boolean bearerToken() {
		return configured() && apiKey.strip().startsWith("eyJ");
	}

	@Override
	public String toString() {
		return "TmdbProperties[baseUrl=" + baseUrl + ", language=" + language + ", apiKey="
				+ (configured() ? "redacted" : "not set") + "]";
	}

}
