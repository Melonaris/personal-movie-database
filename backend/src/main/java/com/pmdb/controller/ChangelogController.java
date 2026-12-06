package com.pmdb.controller;

import com.pmdb.controller.dto.changelog.ChangelogVersionResponse;
import com.pmdb.controller.mapper.ChangelogMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.service.ChangelogService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/changelog}: what is new in each version, for the changelog page (the footer's version links there).
 * The session decides which entries it gets ({@link ChangelogService}); the answer has the same shape in both modes.
 */
@RestController
@RequestMapping("/api/changelog")
public class ChangelogController {

	private final ChangelogService changelog;

	private final ChangelogMapper mapper;

	public ChangelogController(ChangelogService changelog, ChangelogMapper mapper) {
		this.changelog = changelog;
		this.mapper = mapper;
	}

	@GetMapping
	public List<ChangelogVersionResponse> changelog(SessionContext ctx) {
		return mapper.toResponses(changelog.changelog(ctx));
	}

}
