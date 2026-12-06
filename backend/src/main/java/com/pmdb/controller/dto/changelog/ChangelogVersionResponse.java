package com.pmdb.controller.dto.changelog;

import java.util.List;

/**
 * One released version of {@code GET /api/changelog}: {@code version} is its number ({@code 1.4.0}), {@code date} the
 * release date as written in the changelog (empty when there is none).
 */
public record ChangelogVersionResponse(String version, String date, List<ChangelogSectionResponse> sections) {
}
