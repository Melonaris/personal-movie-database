package com.pmdb.controller;

import com.pmdb.controller.dto.shorts.ShortTitleResponse;
import com.pmdb.controller.mapper.ShortMapper;
import com.pmdb.service.ShortService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/shorts/title?link=}: what a link stands for while an entry is still being created (plan.md → Feature
 * 22 "While creating"). It reads and writes nothing of the library, so it answers the same in both modes. 400
 * {@code link} for a link that is no accepted one.
 */
@RestController
@RequestMapping("/api/shorts")
public class ShortTitleController {

	private final ShortService shorts;

	private final ShortMapper mapper;

	public ShortTitleController(ShortService shorts, ShortMapper mapper) {
		this.shorts = shorts;
		this.mapper = mapper;
	}

	@GetMapping("/title")
	public ShortTitleResponse title(@RequestParam(required = false) String link) {
		return mapper.toResponse(shorts.preview(link));
	}

}
