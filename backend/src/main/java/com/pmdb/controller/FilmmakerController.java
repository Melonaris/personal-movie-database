package com.pmdb.controller;

import com.pmdb.controller.dto.filmmaker.FilmmakerResponse;
import com.pmdb.controller.mapper.FilmmakerMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.service.FilmmakerService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Director and creator suggestions (step 20, plan.md → Feature 11): {@code GET /api/filmmakers?q=&limit=}, one list
 * for both fields: the filmmakers the session may see (normal mode: only those a visible, live entry names as director
 * or creator) whose name contains {@code q}, by name. Setting an entry's lists is part of the entry request
 * ({@code directors}, {@code tmdbDirectorIds}, {@code creators}, {@code tmdbCreatorIds}).
 */
@RestController
public class FilmmakerController {

	private final FilmmakerService filmmakers;

	private final FilmmakerMapper mapper;

	public FilmmakerController(FilmmakerService filmmakers, FilmmakerMapper mapper) {
		this.filmmakers = filmmakers;
		this.mapper = mapper;
	}

	@GetMapping("/api/filmmakers")
	public List<FilmmakerResponse> search(SessionContext ctx, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "50") int limit) {
		return mapper.toResponses(filmmakers.search(ctx, q, limit));
	}

}
