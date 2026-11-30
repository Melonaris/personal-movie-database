package com.pmdb.controller;

import com.pmdb.controller.dto.tmdb.SimilarMediaResponse;
import com.pmdb.controller.dto.tmdb.TmdbDiffResponse;
import com.pmdb.controller.dto.tmdb.TmdbSearchResultResponse;
import com.pmdb.controller.dto.tmdb.TmdbPreviewView;
import com.pmdb.controller.mapper.TmdbDtoMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.model.enums.EntryType;
import com.pmdb.service.TmdbService;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * TMDB, proxied (the key never reaches the browser). Nothing here saves anything.
 * <ul>
 * <li>{@code GET /api/tmdb/search?query=&type=}: TMDB search results</li>
 * <li>{@code GET /api/tmdb/preview?tmdbId=&type=}: TMDB's values mapped to the entry's fields (full mode: plus
 * {@code hidden}, pre-ticked for a title TMDB flags adult or softcore)</li>
 * <li>{@code GET /api/entries/{id}/tmdb-diff}: the comparison screen of an entry with a TMDB id (only differing
 * fields); a hidden entry in normal mode is a bare 404 like any other id the session can't see</li>
 * <li>{@code GET /api/entries/{id}/similar-media}: the titles TMDB recommends for the entry's TMDB title (step 33), each
 * with the session's library entry of that TMDB id, if any; an entry without a TMDB id has none; a hidden entry in
 * normal mode is a bare 404</li>
 * </ul>
 * Without a configured key (or when TMDB is down) these answer 503 {@code {"errors": {"tmdb": message}}}; an id TMDB
 * doesn't know is a bare 404.
 */
@RestController
public class TmdbController {

	private final TmdbService tmdb;

	private final TmdbDtoMapper mapper;

	public TmdbController(TmdbService tmdb, TmdbDtoMapper mapper) {
		this.tmdb = tmdb;
		this.mapper = mapper;
	}

	@GetMapping("/api/tmdb/search")
	public List<TmdbSearchResultResponse> search(SessionContext ctx, @RequestParam(required = false) String query,
			@RequestParam(required = false) EntryType type) {
		return mapper.toResults(tmdb.search(ctx, type, query));
	}

	@GetMapping("/api/tmdb/preview")
	public TmdbPreviewView preview(SessionContext ctx, @RequestParam(required = false) Integer tmdbId,
			@RequestParam(required = false) EntryType type) {
		return mapper.toPreview(ctx, tmdb.preview(ctx, type, tmdbId));
	}

	@GetMapping("/api/entries/{id}/tmdb-diff")
	public TmdbDiffResponse diff(SessionContext ctx, @PathVariable UUID id) {
		return mapper.toDiff(tmdb.diff(ctx, id));
	}

	@GetMapping("/api/entries/{id}/similar-media")
	public List<SimilarMediaResponse> similarMedia(SessionContext ctx, @PathVariable UUID id) {
		return mapper.toSimilarMedia(tmdb.similarMedia(ctx, id));
	}

}
