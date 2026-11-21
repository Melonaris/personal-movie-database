package com.pmdb.controller.dto.cast;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * {@code PATCH /api/people/{id}} body: {@code {"hidden": true|false}}, full mode only (the endpoint doesn't exist for
 * other sessions, see {@code FullAccessPersonController}). {@code hidden} is kept as the raw JSON value and only
 * interpreted for a full session, like every request's {@code hidden}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PersonUpdateRequest(Object hidden) {
}
