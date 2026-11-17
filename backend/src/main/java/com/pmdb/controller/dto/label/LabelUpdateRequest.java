package com.pmdb.controller.dto.label;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * {@code PATCH /api/tags/{id}} / {@code /api/genres/{id}} body: {@code {"hidden": true|false}}, full mode only.
 * <p>
 * {@code hidden} is kept as the raw JSON value and only interpreted for a full session (see the label mapper). A
 * typed {@code Boolean} would make {@code "hidden":"x"} a 400 in normal mode and so reveal that the property exists;
 * this way normal mode ignores any value exactly like an unknown property.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LabelUpdateRequest(Object hidden) {
}
