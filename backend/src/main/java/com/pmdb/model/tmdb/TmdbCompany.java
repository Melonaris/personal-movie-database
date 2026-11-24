package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * One of TMDB's {@code production_companies} (movies and series) or {@code networks} (series), step 21: TMDB's id
 * (company and network ids are separate id spaces) and name; the logo and country are not used.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbCompany(Integer id, String name) {
}
