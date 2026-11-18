package com.pmdb.controller;

import com.pmdb.controller.dto.watch.ContinueWatchingResponse;
import com.pmdb.controller.dto.watch.EndWatchthroughRequest;
import com.pmdb.controller.dto.watch.StartWatchthroughRequest;
import com.pmdb.controller.dto.watch.WatchthroughProgressRequest;
import com.pmdb.controller.dto.watch.WatchthroughResponse;
import com.pmdb.controller.dto.watch.WatchthroughsResponse;
import com.pmdb.controller.mapper.EntryMapper;
import com.pmdb.controller.mapper.WatchMapper;
import com.pmdb.security.SessionContext;
import com.pmdb.service.WatchthroughService;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Series progress and "Continue watching". An entry the session can't see (hidden in normal mode, or not existing)
 * answers with a bare 404 on every call, and "Continue watching" never lists it. Starting a watchthrough sets the
 * entry's status to WATCHED; the client reloads the entry to see it.
 * <ul>
 * <li>{@code GET /api/entries/{id}/watchthroughs}: {@code {items, seasons}}, newest first</li>
 * <li>{@code POST /api/entries/{id}/watchthroughs} {@code {startedOn?, currentSeason?, currentEpisode?}}: starts one
 * (series only, at most one in progress)</li>
 * <li>{@code PUT /api/entries/{id}/watchthroughs/{wid}/progress} {@code {currentSeason, currentEpisode}}: checked
 * against the season data</li>
 * <li>{@code POST /api/entries/{id}/watchthroughs/{wid}/finish} and {@code /abandon} {@code {finishedOn?}}</li>
 * <li>{@code DELETE /api/entries/{id}/watchthroughs/{wid}}</li>
 * <li>{@code GET /api/continue-watching}: series with a watchthrough in progress</li>
 * </ul>
 */
@RestController
public class WatchthroughController {

	private final WatchthroughService watchthroughs;

	private final WatchMapper mapper;

	private final EntryMapper entryMapper;

	public WatchthroughController(WatchthroughService watchthroughs, WatchMapper mapper, EntryMapper entryMapper) {
		this.watchthroughs = watchthroughs;
		this.mapper = mapper;
		this.entryMapper = entryMapper;
	}

	@GetMapping("/api/entries/{id}/watchthroughs")
	public WatchthroughsResponse list(SessionContext ctx, @PathVariable UUID id) {
		return mapper.toResponse(watchthroughs.list(ctx, id));
	}

	@PostMapping("/api/entries/{id}/watchthroughs")
	@ResponseStatus(HttpStatus.CREATED)
	public WatchthroughResponse start(SessionContext ctx, @PathVariable UUID id,
			@Valid @RequestBody(required = false) StartWatchthroughRequest request) {
		StartWatchthroughRequest r = request == null ? new StartWatchthroughRequest(null, null, null) : request;
		return mapper.toResponse(watchthroughs.start(ctx, id, r.startedOn(), r.currentSeason(), r.currentEpisode()));
	}

	@PutMapping("/api/entries/{id}/watchthroughs/{wid}/progress")
	public WatchthroughResponse progress(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID wid,
			@Valid @RequestBody WatchthroughProgressRequest request) {
		return mapper.toResponse(
				watchthroughs.updateProgress(ctx, id, wid, request.currentSeason(), request.currentEpisode()));
	}

	@PostMapping("/api/entries/{id}/watchthroughs/{wid}/finish")
	public WatchthroughResponse finish(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID wid,
			@RequestBody(required = false) EndWatchthroughRequest request) {
		return mapper.toResponse(watchthroughs.finish(ctx, id, wid, request == null ? null : request.finishedOn()));
	}

	@PostMapping("/api/entries/{id}/watchthroughs/{wid}/abandon")
	public WatchthroughResponse abandon(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID wid,
			@RequestBody(required = false) EndWatchthroughRequest request) {
		return mapper.toResponse(watchthroughs.abandon(ctx, id, wid, request == null ? null : request.finishedOn()));
	}

	@DeleteMapping("/api/entries/{id}/watchthroughs/{wid}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID wid) {
		watchthroughs.delete(ctx, id, wid);
	}

	@GetMapping("/api/continue-watching")
	public List<ContinueWatchingResponse> continueWatching(SessionContext ctx) {
		return watchthroughs.continueWatching(ctx)
			.stream()
			.map(c -> new ContinueWatchingResponse(entryMapper.toView(ctx, c.entry()),
					mapper.toResponse(c.watchthrough())))
			.toList();
	}

}
