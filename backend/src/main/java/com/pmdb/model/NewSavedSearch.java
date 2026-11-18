package com.pmdb.model;

import com.pmdb.model.search.SearchQuery;

/**
 * A saved search to create.
 *
 * @param name the name to show, as the client sent it (the service trims and checks it)
 * @param query the filter and sort as a model query, which the service checks for the session's mode
 * @param definition the same filter and sort as JSON, stored and returned as it is
 */
public record NewSavedSearch(String name, SearchQuery query, String definition) {
}
