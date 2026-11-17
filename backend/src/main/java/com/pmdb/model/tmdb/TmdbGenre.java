package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** A genre as TMDB sends it ({@code genres[]} of a movie or tv show). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbGenre(Integer id, String name) {
}
