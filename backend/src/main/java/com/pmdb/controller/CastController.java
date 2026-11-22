package com.pmdb.controller;

import com.pmdb.controller.dto.cast.CastRoleResponse;
import com.pmdb.controller.dto.cast.CastRoleUpdateRequest;
import com.pmdb.controller.dto.cast.NewRoleRequest;
import com.pmdb.controller.mapper.CastMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.service.CastService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * An entry's cast (step 13, plan.md → Feature 5 "Entry page"). An entry the session can't see (hidden in normal mode,
 * trashed, not existing), a role of another entry, a nonexistent role and, in normal mode, a hidden actor's role all
 * answer with a bare 404. Roles are picked from TMDB with {@code EntryRequest.addCast}.
 * <ul>
 * <li>{@code GET /api/entries/{id}/cast}: the roles the session may see, in billing order</li>
 * <li>{@code POST /api/entries/{id}/cast} {@code {person: {id} | {name}, character?, voice?}}: adds an actor by hand
 * (decision D4), also on entries without a TMDB id; an actor the session can't see is the 400 {@code person.id} of an
 * unknown one; a pair (actor, character) the entry already has is not added again, the answer is that role</li>
 * <li>{@code PATCH /api/entries/{id}/cast/{roleId}} {@code {character?, voice?}}: changes one (PATCH semantics)</li>
 * <li>{@code DELETE /api/entries/{id}/cast/{roleId}}: removes one; the actor stays</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/entries/{id}/cast")
public class CastController {

	private final CastService cast;

	private final CastMapper mapper;

	public CastController(CastService cast, CastMapper mapper) {
		this.cast = cast;
		this.mapper = mapper;
	}

	@GetMapping
	public List<CastRoleResponse> list(SessionContext ctx, @PathVariable UUID id) {
		return mapper.toRoles(ctx, cast.list(ctx, id));
	}

	/** Adds an actor by hand (decision D4): an existing one the session can see by id, or a new one by name. */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public CastRoleResponse add(SessionContext ctx, @PathVariable UUID id, @Valid @RequestBody NewRoleRequest request) {
		return mapper.toRole(ctx, cast.add(ctx, id, mapper.toNewRole(request)));
	}

	@PatchMapping("/{roleId}")
	public CastRoleResponse update(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID roleId,
			@Valid @RequestBody(required = false) CastRoleUpdateRequest request) {
		return mapper.toRole(ctx, cast.update(ctx, id, roleId, mapper.toChange(request)));
	}

	@DeleteMapping("/{roleId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(SessionContext ctx, @PathVariable UUID id, @PathVariable UUID roleId) {
		cast.remove(ctx, id, roleId);
	}

}
