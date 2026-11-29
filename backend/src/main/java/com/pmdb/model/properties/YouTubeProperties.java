package com.pmdb.model.properties;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * YouTube's oEmbed address, from which the titles of YouTube shorts are read once while adding them (step 30, plan.md
 * → Feature 22 "Titles"). No key. {@code timeout} caps one request, {@code budget} the whole add (all titles of one
 * request are read at the same time); a title that isn't there by then stays empty. Tests point {@code oembedUrl} at
 * WireMock.
 */
@ConfigurationProperties(prefix = "app.youtube")
public record YouTubeProperties(@DefaultValue("https://www.youtube.com/oembed") String oembedUrl,
		@DefaultValue("2s") Duration timeout, @DefaultValue("4s") Duration budget) {
}
