package com.pmdb.controller;

import com.pmdb.controller.dto.cast.PersonUpdateRequest;
import com.pmdb.controller.dto.cast.PersonView;
import com.pmdb.controller.mapper.CastMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.security.FullAccessOnly;
import com.pmdb.service.PersonService;
import java.util.UUID;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Full mode only (step 13): {@code PATCH /api/people/{id}} with {@code {"hidden": true|false}} hides or shows an actor
 * (and so its roles; never the entries). For a normal session (and without one) the path doesn't exist
 * ({@link FullAccessOnly}); the service still ignores {@code hidden} for anything but a full session.
 */
@FullAccessOnly
public class FullAccessPersonController {

	private final PersonService people;

	private final CastMapper mapper;

	public FullAccessPersonController(PersonService people, CastMapper mapper) {
		this.people = people;
		this.mapper = mapper;
	}

	@PatchMapping("/api/people/{id}")
	public PersonView update(SessionContext ctx, @PathVariable UUID id,
			@RequestBody(required = false) PersonUpdateRequest request) {
		return mapper.toView(ctx, people.setHidden(ctx, id, mapper.hiddenOf(ctx, request)));
	}

}
