package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * TMDB's {@code keywords} appended to a details request (step 34, plan.md → Feature 25). TMDB names the list
 * differently by type: a movie's is {@code keywords}, a series' is {@code results}; each item is TMDB's keyword id and
 * name. Absent = none.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbKeywords(List<Keyword> keywords, List<Keyword> results) {

	/** One TMDB keyword: its id and name. */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Keyword(Integer id, String name) {
	}

	/** The keywords of either shape, in TMDB's order (a movie's {@code keywords}, then a series' {@code results}). */
	public List<Keyword> all() {
		return Stream.of(keywords, results).filter(Objects::nonNull).flatMap(List::stream).toList();
	}

}
