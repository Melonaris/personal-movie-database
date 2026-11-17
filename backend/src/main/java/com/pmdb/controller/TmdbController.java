package com.pmdb.controller;

import com.pmdb.controller.dto.tmdb.TmdbSearchResultResponse;
import com.pmdb.controller.dto.tmdb.TmdbValuesResponse;
import com.pmdb.controller.mapper.TmdbDtoMapper;
import com.pmdb.model.enums.EntryType;
import com.pmdb.security.SessionContext;
import com.pmdb.service.TmdbService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * TMDB, proxied (the key never reaches the browser). Nothing here saves anything.
 * <ul>
 * <li>{@code GET /api/tmdb/search?query=&type=}: TMDB search results</li>
 * <li>{@code GET /api/tmdb/preview?tmdbId=&type=}: TMDB's values mapped to the entry's fields</li>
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
	public List<TmdbSearchResultResponse> search(@RequestParam(required = false) String query,
			@RequestParam(required = false) EntryType type) {
		return mapper.toResults(tmdb.search(type, query));
	}

	@GetMapping("/api/tmdb/preview")
	public TmdbValuesResponse preview(SessionContext ctx, @RequestParam(required = false) Integer tmdbId,
			@RequestParam(required = false) EntryType type) {
		return mapper.toValues(tmdb.preview(ctx, type, tmdbId));
	}

}
