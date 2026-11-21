package com.pmdb.controller;

import com.pmdb.controller.dto.cast.PersonView;
import com.pmdb.controller.dto.cast.PictureRequest;
import com.pmdb.controller.mapper.CastMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.service.PersonService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Actors (step 13). An actor the session can't see (in normal mode a hidden one, or one only hidden or trashed entries
 * have a role of) answers with the bare 404 of a nonexistent id. No endpoint here uses the path
 * {@code /api/people/{id}} itself: that is the full-only {@code FullAccessPersonController}, which must answer every
 * other session exactly like an unknown path (no 405 from a method this controller maps).
 * <ul>
 * <li>{@code PUT /api/people/{id}/picture} {@code {pictureUrl}}: sets or changes the picture (http / https, at most
 * 2000 characters, no user info)</li>
 * <li>{@code DELETE /api/people/{id}/picture}: removes it</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/people")
public class PersonController {

	private final PersonService people;

	private final CastMapper mapper;

	public PersonController(PersonService people, CastMapper mapper) {
		this.people = people;
		this.mapper = mapper;
	}

	@PutMapping("/{id}/picture")
	public PersonView setPicture(SessionContext ctx, @PathVariable UUID id, @Valid @RequestBody PictureRequest request) {
		return mapper.toView(ctx, people.setPicture(ctx, id, request.pictureUrl()));
	}

	@DeleteMapping("/{id}/picture")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void removePicture(SessionContext ctx, @PathVariable UUID id) {
		people.removePicture(ctx, id);
	}

}
