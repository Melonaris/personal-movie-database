package com.pmdb.controller;

import com.pmdb.controller.dto.watch.WatchEventRequest;
import com.pmdb.controller.dto.watch.WatchEventResponse;
import com.pmdb.controller.mapper.WatchMapper;
import com.pmdb.security.SessionContext;
import com.pmdb.service.WatchEventService;
import jakarta.validation.Valid;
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
 * The watch log of a movie. An entry the session can't see (hidden in normal mode, or not existing) answers with a bare
 * 404 on every call. Logging a viewing sets the entry's status to WATCHED; the client reloads the entry to see it.
 * <ul>
 * <li>{@code GET /api/entries/{id}/watch-events}: the viewings, newest first</li>
 * <li>{@code POST /api/entries/{id}/watch-events} {@code {watchedOn?, note?}}: logs one (movies only)</li>
 * <li>{@code PUT /api/entries/{id}/watch-events/{eventId}} {@code {watchedOn, note?}}: changes one</li>
 * <li>{@code DELETE /api/entries/{id}/watch-events/{eventId}}</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/entries/{id}/watch-events")
public class WatchEventController {

	private final WatchEventService events;

	private final WatchMapper mapper;

	public WatchEventController(WatchEventService events, WatchMapper mapper) {
		this.events = events;
		this.mapper = mapper;
	}

	@GetMapping
	public List<WatchEventResponse> list(SessionContext ctx, @PathVariable UUID id) {
		return mapper.toEventResponses(events.list(ctx, id));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public WatchEventResponse add(SessionContext ctx, @PathVariable UUID id,
			@Valid @RequestBody(required = false) WatchEventRequest request) {
		WatchEventRequest r = request == null ? new WatchEventRequest(null, null) : request;
		return mapper.toResponse(events.add(ctx, id, r.watchedOn(), r.note()));
	}

	@PutMapping("/{eventId}")
	public WatchEventResponse update(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID eventId,
			@Valid @RequestBody WatchEventRequest request) {
		return mapper.toResponse(events.update(ctx, id, eventId, request.watchedOn(), request.note()));
	}

	@DeleteMapping("/{eventId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID eventId) {
		events.delete(ctx, id, eventId);
	}

}
