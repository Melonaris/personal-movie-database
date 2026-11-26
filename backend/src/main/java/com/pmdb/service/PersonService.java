package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.BrowsedPerson;
import com.pmdb.model.EntryListQuery;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.PersonBrowseQuery;
import com.pmdb.model.PersonEntries;
import com.pmdb.model.PictureTask;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Person;
import com.pmdb.repository.CastRoleRepository;
import com.pmdb.repository.PersonAggregates;
import com.pmdb.repository.PersonRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Actors (plan.md → Feature 5, step 13): the picture and the hidden flag; the Actors page (step 22, Feature 13). Every
 * actor is found through {@code PersonRepository.find(ctx, id)}, so in normal mode a hidden actor, and one that only
 * hidden or trashed entries have a role of, is the bare 404 of a nonexistent id.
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

	/**
	 * Sets or changes the actor's picture; the URL rule is {@link PictureUrls} (400 {@code pictureUrl}). Clears the
	 * unknown mark in the same update (step 25; V13's CHECK is the backstop).
	 */
	public Person setPicture(SessionContext ctx, UUID id, String pictureUrl) {
		Person person = load(ctx, id);
		person.setPictureUrl(PictureUrls.check(pictureUrl, "pictureUrl"));
		person.setPictureUnknown(false);
		return person;
	}

	/**
	 * Sets or clears the actor's unknown mark ("Leave empty" on an actor picture task, step 25, plan.md → Feature 16):
	 * a marked actor is no task. Only an actor without a picture can be marked (400 {@code pictureUnknown}; closest
	 * reading: the mark only means something without a picture); clearing is always allowed. Both modes; an actor the
	 * session can't see is the bare 404.
	 */
	public void markPictureUnknown(SessionContext ctx, UUID id, boolean unknown) {
		Person person = load(ctx, id);
		if (unknown && person.getPictureUrl() != null) {
			throw new FieldValidationException("pictureUnknown", "is only possible while the actor has no picture");
		}
		person.setPictureUnknown(unknown);
	}

	/** Removes the actor's picture (the stand-in shows again); doesn't set the unknown mark (step 25). */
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
			.sorted(newestFirst(Entry::getReleaseDate, Entry::getTitle, Entry::getId))
			.toList();
		List<EntryWithStates> withStates = entryService.withStates(ctx, sorted);
		return new PersonEntries(person, withStates.stream()
			.map(e -> new PersonEntries.EntryRoles(e, byEntry.get(e.entry().getId())))
			.toList());
	}

	/**
	 * The Actors page (step 22, plan.md → Feature 13): one page of the actors the session can see with a role on a live
	 * entry, each with its count of live entries the session can see and the newest of them (the one the person page
	 * lists first). The full-mode filter ({@code hidden}) and {@code hasHiddenEntries} exist for a full session only:
	 * a normal session gets exactly the answer without them.
	 */
	@Transactional(readOnly = true)
	public Page<BrowsedPerson> browse(SessionContext ctx, PersonBrowseQuery query) {
		Page<PersonAggregates.Counted> page = people.browse(ctx, ctx.fullAccess() ? query : query.withoutHiddenFilter());
		List<UUID> ids = page.getContent().stream().map(c -> c.person().getId()).toList();
		Map<UUID, BrowsedPerson.Latest> latest = new HashMap<>();
		people.liveEntriesOf(ctx, ids)
			.stream()
			.sorted(newestFirst(PersonAggregates.EntryOfPerson::releaseDate, PersonAggregates.EntryOfPerson::title,
					PersonAggregates.EntryOfPerson::entryId))
			.forEach(e -> latest.putIfAbsent(e.personId(),
					new BrowsedPerson.Latest(e.entryId(), e.title(), e.releaseDate())));
		return page.map(c -> new BrowsedPerson(c.person(), c.entryCount(), latest.get(c.person().getId()),
				ctx.fullAccess() && c.hasHiddenEntries()));
	}

	/**
	 * The person page's order of an actor's entries: newest release first, entries without a release date last, then
	 * title ignoring case, then id. The Actors page's "Latest" is the first entry in it.
	 */
	private static <T> Comparator<T> newestFirst(Function<T, LocalDate> releaseDate, Function<T, String> title,
			Function<T, UUID> id) {
		return Comparator.comparing(releaseDate, Comparator.nullsLast(Comparator.<LocalDate>reverseOrder()))
			.thenComparing(title, String.CASE_INSENSITIVE_ORDER)
			.thenComparing(id);
	}

	/**
	 * One page of the actor picture tasks (step 25, plan.md → Feature 16): the actors with a role on a live entry the
	 * session can see, without a picture and without the unknown mark, by name ignoring case then id. In normal mode a
	 * hidden actor, or one only hidden or trashed entries use, is neither listed nor counted. {@code page} below 0 is 0,
	 * {@code size} is clamped to 1 … {@link EntryListQuery#MAX_SIZE}.
	 */
	@Transactional(readOnly = true)
	public Page<PictureTask> pictureTasks(SessionContext ctx, int page, int size) {
		return people.pictureTasks(ctx, Math.max(0, page), Math.clamp(size, 1, EntryListQuery.MAX_SIZE))
			.map(c -> new PictureTask(c.person(), c.entryCount()));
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
