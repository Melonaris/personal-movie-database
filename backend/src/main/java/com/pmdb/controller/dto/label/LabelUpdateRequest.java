package com.pmdb.controller.dto.label;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * {@code PATCH /api/tags/{id}} / {@code /api/genres/{id}} body: {@code {"hidden": true|false}}, full mode only (the
 * endpoints don't exist for other sessions, see {@code FullAccessLabelController}).
 * <p>
 * {@code hidden} is kept as the raw JSON value and only interpreted for a full session (see the label mapper), like
 * every request's {@code hidden}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LabelUpdateRequest(Object hidden) {
}
