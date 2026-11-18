package com.pmdb.controller;

import com.pmdb.controller.dto.PageResponse;
import com.pmdb.controller.dto.entry.EntryView;
import com.pmdb.controller.dto.search.SearchRequest;
import com.pmdb.controller.mapper.EntryMapper;
import com.pmdb.controller.mapper.SearchMapper;
import com.pmdb.security.SessionContext;
import com.pmdb.service.SearchService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /api/entries/search}: the dynamic search. The body is a {@link SearchRequest} (filter tree, sort, page,
 * size; all optional); the answer is one page of entries in the session's shape, exactly like {@code GET
 * /api/entries}. In normal mode hidden entries are never matched or counted, hidden tags and genres match nothing,
 * and the {@code hidden} field is unknown. Invalid trees are a 400 {@code {"errors": {position: message}}}.
 */
@RestController
@RequestMapping("/api/entries/search")
public class SearchController {

	private final SearchService search;

	private final SearchMapper searchMapper;

	private final EntryMapper entryMapper;

	public SearchController(SearchService search, SearchMapper searchMapper, EntryMapper entryMapper) {
		this.search = search;
		this.searchMapper = searchMapper;
		this.entryMapper = entryMapper;
	}

	@PostMapping
	public PageResponse<EntryView> search(SessionContext ctx, @RequestBody(required = false) SearchRequest request) {
		return entryMapper.toPage(ctx, search.search(ctx, searchMapper.toQuery(request)));
	}

}
