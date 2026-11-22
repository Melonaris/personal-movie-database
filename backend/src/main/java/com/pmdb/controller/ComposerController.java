package com.pmdb.controller;

import com.pmdb.controller.dto.composer.ComposerResponse;
import com.pmdb.controller.mapper.ComposerMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.service.ComposerService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Composer suggestions (step 15, plan.md → Feature 6): {@code GET /api/composers?q=&limit=}, the composers the session
 * may see (normal mode: only those a visible, live entry names) whose name contains {@code q}, by name. Setting an
 * entry's composer is part of the entry request ({@code composer}, {@code tmdbComposerId}).
 */
@RestController
public class ComposerController {

	private final ComposerService composers;

	private final ComposerMapper mapper;

	public ComposerController(ComposerService composers, ComposerMapper mapper) {
		this.composers = composers;
		this.mapper = mapper;
	}

	@GetMapping("/api/composers")
	public List<ComposerResponse> search(SessionContext ctx, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "50") int limit) {
		return mapper.toResponses(composers.search(ctx, q, limit));
	}

}
