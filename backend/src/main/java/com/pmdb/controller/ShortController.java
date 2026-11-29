package com.pmdb.controller;

import com.pmdb.controller.dto.shorts.ShortAddRequest;
import com.pmdb.controller.dto.shorts.ShortOrderRequest;
import com.pmdb.controller.dto.shorts.ShortResponse;
import com.pmdb.controller.mapper.ShortMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.service.ShortService;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The shorts of an entry (step 30, plan.md → Feature 22). An entry the session can't see (hidden in normal mode, in
 * the trash or not existing) answers with a bare 404 on every call, and so does a short id that is not this entry's.
 * <ul>
 * <li>{@code GET /api/entries/{id}/shorts}: the ordered list {@code [{id, video, title?}]}</li>
 * <li>{@code POST /api/entries/{id}/shorts} {@code {links}}: appends 1 to 20 links, all or none; the list</li>
 * <li>{@code PUT /api/entries/{id}/shorts/order} {@code {ids}}: saves the order; the list</li>
 * <li>{@code DELETE /api/entries/{id}/shorts/{shortId}}: removes one (204)</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/entries/{id}/shorts")
public class ShortController {

	private final ShortService shorts;

	private final ShortMapper mapper;

	public ShortController(ShortService shorts, ShortMapper mapper) {
		this.shorts = shorts;
		this.mapper = mapper;
	}

	@GetMapping
	public List<ShortResponse> list(SessionContext ctx, @PathVariable UUID id) {
		return mapper.toResponses(shorts.list(ctx, id));
	}

	@PostMapping
	public List<ShortResponse> add(SessionContext ctx, @PathVariable UUID id,
			@RequestBody(required = false) ShortAddRequest request) {
		return mapper.toResponses(shorts.add(ctx, id, request == null ? null : request.links()));
	}

	@PutMapping("/order")
	public List<ShortResponse> order(SessionContext ctx, @PathVariable UUID id,
			@RequestBody(required = false) ShortOrderRequest request) {
		return mapper.toResponses(shorts.order(ctx, id, request == null ? null : request.ids()));
	}

	@DeleteMapping("/{shortId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void remove(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID shortId) {
		shorts.remove(ctx, id, shortId);
	}

}
