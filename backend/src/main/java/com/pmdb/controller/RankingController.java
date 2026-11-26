package com.pmdb.controller;

import com.pmdb.controller.dto.ranking.RankingStatusResponse;
import com.pmdb.controller.dto.ranking.RoundResponse;
import com.pmdb.controller.dto.ranking.RoundSubmitRequest;
import com.pmdb.controller.mapper.RankingMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.security.SessionCookie;
import com.pmdb.service.RankingService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The entry ranking (step 23.4, plan.md → Feature 14 "Endpoints and hidden mode"). Everything works on the session's
 * eligible entries, so normal mode never gets, counts or submits a hidden entry. The same responses in both modes.
 * <ul>
 * <li>{@code GET /api/ranking/round?include=}: the next round's 5 entries and its token, or 204 below 5 eligible
 * entries. {@code include} is an entry that must be in the round; an id the session can't use (unknown, hidden in
 * normal mode, not eligible, not an id at all) is ignored like a missing one.</li>
 * <li>{@code POST /api/ranking/rounds} {@code {token, places: [{entry, place}]}}: stores the round and updates the
 * ratings, 204. Every refused round is the same 400 {@code {"errors": {"round": ...}}}.</li>
 * <li>{@code GET /api/ranking/status}: {@code needsRounds}, {@code canRank}, {@code unranked}.</li>
 * </ul>
 * The round token is bound to the session (its cookie), so the controller hands the cookie's value to the service.
 */
@RestController
@RequestMapping("/api/ranking")
public class RankingController {

	private final RankingService ranking;

	private final RankingMapper mapper;

	public RankingController(RankingService ranking, RankingMapper mapper) {
		this.ranking = ranking;
		this.mapper = mapper;
	}

	@GetMapping("/round")
	public ResponseEntity<RoundResponse> round(SessionContext ctx, @RequestParam(required = false) String include,
			HttpServletRequest request) {
		return ranking.pick(ctx, sessionToken(request), idOrNull(include))
			.map(round -> ResponseEntity.ok(mapper.toResponse(round)))
			.orElseGet(() -> ResponseEntity.noContent().build());
	}

	@PostMapping("/rounds")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void submit(SessionContext ctx, @RequestBody(required = false) RoundSubmitRequest body,
			HttpServletRequest request) {
		ranking.submit(ctx, sessionToken(request), body == null ? null : body.token(),
				mapper.toPlaces(body == null ? null : body.places()));
	}

	@GetMapping("/status")
	public RankingStatusResponse status(SessionContext ctx) {
		return mapper.toResponse(ranking.status(ctx));
	}

	/** The session cookie's value; an authenticated request always has one (SessionAuthFilter). */
	private static String sessionToken(HttpServletRequest request) {
		return SessionCookie.read(request).orElseThrow(() -> new IllegalStateException("no session cookie"));
	}

	/** {@code include} as sent; anything that isn't an id counts as missing (plan.md: "ignored like a missing one"). */
	private static UUID idOrNull(String include) {
		if (include == null || include.isBlank()) {
			return null;
		}
		try {
			return UUID.fromString(include.trim());
		}
		catch (IllegalArgumentException e) {
			return null;
		}
	}

}
