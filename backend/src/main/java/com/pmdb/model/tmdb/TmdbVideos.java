package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * A title's {@code videos} (TMDB v3, appended to the details request with {@code append_to_response=…,videos}, step
 * 16), only what the app reads. {@code language} is TMDB's {@code iso_639_1} (null for a video without a language),
 * {@code publishedAt} an ISO instant as text (compared as text: TMDB writes them all in the same form).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbVideos(List<Video> results) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Video(String key, String site, String type, Boolean official,
			@JsonProperty("iso_639_1") String language, @JsonProperty("published_at") String publishedAt) {
	}

}
