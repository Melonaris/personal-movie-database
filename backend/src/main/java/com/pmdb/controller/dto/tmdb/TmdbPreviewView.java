package com.pmdb.controller.dto.tmdb;

/**
 * Either preview shape ({@code GET /api/tmdb/preview}): {@link TmdbValuesResponse} (normal) or
 * {@link FullTmdbPreviewResponse} (full, with the {@code hidden} pre-tick).
 */
public sealed interface TmdbPreviewView permits TmdbValuesResponse, FullTmdbPreviewResponse {
}
