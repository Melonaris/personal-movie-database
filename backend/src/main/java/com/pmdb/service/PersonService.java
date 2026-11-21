package com.pmdb.service;

import com.pmdb.exception.NotFoundException;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.PersonEntries;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Person;
import com.pmdb.repository.CastRoleRepository;
import com.pmdb.repository.PersonRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

	private final CastRoleRepository roles;

	private final EntryService entryService;

	public PersonService(PersonRepository people, CastRoleRepository roles, EntryService entryService) {
		this.people = people;
		this.roles = roles;
		this.entryService = entryService;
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

	/**
	 * The person page (decision D1): the actor (404 if the session can't see it) and every live entry the session can
	 * see with a role of it, with its roles there; newest release first, entries without a release date last, then title
	 * ignoring case. Never a count or a trace of other entries.
	 */
	@Transactional(readOnly = true)
	public PersonEntries entries(SessionContext ctx, UUID id) {
		Person person = load(ctx, id);
		Map<UUID, List<CastRole>> byEntry = new LinkedHashMap<>();
		Map<UUID, Entry> entriesById = new LinkedHashMap<>();
		for (CastRole role : roles.findForPerson(ctx, id)) {
			byEntry.computeIfAbsent(role.getEntry().getId(), k -> new ArrayList<>()).add(role);
			entriesById.putIfAbsent(role.getEntry().getId(), role.getEntry());
		}
		List<Entry> sorted = entriesById.values()
			.stream()
			.sorted(Comparator.comparing(Entry::getReleaseDate, Comparator.nullsLast(Comparator.reverseOrder()))
				.thenComparing(Entry::getTitle, String.CASE_INSENSITIVE_ORDER)
				.thenComparing(Entry::getId))
			.toList();
		List<EntryWithStates> withStates = entryService.withStates(ctx, sorted);
		return new PersonEntries(person, withStates.stream()
			.map(e -> new PersonEntries.EntryRoles(e, byEntry.get(e.entry().getId())))
			.toList());
	}

	/** Actors the session can see whose name contains {@code q} (the actor suggestions, decision D2), by name. */
	@Transactional(readOnly = true)
	public List<Person> search(SessionContext ctx, String q, int limit) {
		return people.search(ctx, q, limit);
	}

	private Person load(SessionContext ctx, UUID id) {
		return people.find(ctx, id).orElseThrow(NotFoundException::new);
	}

}
