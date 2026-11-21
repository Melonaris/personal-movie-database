package com.pmdb.service;

import com.pmdb.exception.NotFoundException;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Person;
import com.pmdb.repository.PersonRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Actors (plan.md → Feature 5, step 13): the picture and the hidden flag. Every actor is found through
 * {@code PersonRepository.find(ctx, id)}, so in normal mode a hidden actor, and one that only hidden or trashed entries
 * have a role of, is the bare 404 of a nonexistent id.
 * <p>
 * One picture per actor, shown in both modes (residual risk 7, accepted 2026-11-21).
 */
@Service
@Transactional
public class PersonService {

	private final PersonRepository people;

	public PersonService(PersonRepository people) {
		this.people = people;
	}

	/** Sets or changes the actor's picture; the URL rule is {@link PictureUrls} (400 {@code pictureUrl}). */
	public Person setPicture(SessionContext ctx, UUID id, String pictureUrl) {
		Person person = load(ctx, id);
		person.setPictureUrl(PictureUrls.check(pictureUrl, "pictureUrl"));
		return person;
	}

	/** Removes the actor's picture (the stand-in shows again). */
	public void removePicture(SessionContext ctx, UUID id) {
		load(ctx, id).setPictureUrl(null);
	}

	/**
	 * Hides or shows an actor: full mode only (the endpoint doesn't exist for other sessions; a normal session reaching
	 * this anyway gets the 404 of an unknown id and nothing changes). Hiding an actor hides it and its roles, never the
	 * entries. {@code hidden} null changes nothing.
	 */
	public Person setHidden(SessionContext ctx, UUID id, Boolean hidden) {
		if (!ctx.fullAccess()) {
			throw new NotFoundException();
		}
		Person person = load(ctx, id);
		if (hidden != null) {
			person.setHidden(hidden);
		}
		return person;
	}

	/** An actor the session may see. */
	@Transactional(readOnly = true)
	public Person get(SessionContext ctx, UUID id) {
		return load(ctx, id);
	}

	private Person load(SessionContext ctx, UUID id) {
		return people.find(ctx, id).orElseThrow(NotFoundException::new);
	}

}
