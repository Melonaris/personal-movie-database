package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.CollectionDetail;
import com.pmdb.model.CollectionEdit;
import com.pmdb.model.CollectionInfo;
import com.pmdb.model.NewCollection;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CollectionChild;
import com.pmdb.model.entity.CollectionMember;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.EntryCollection;
import com.pmdb.repository.CollectionChildRepository;
import com.pmdb.repository.CollectionMemberRepository;
import com.pmdb.repository.CollectionReachRepository;
import com.pmdb.repository.CollectionRepository;
import com.pmdb.repository.EntryRepository;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Collections (step 28, plan.md → Feature 20): the list and one collection's page, create with the first members, the
 * edit of the own fields and the parents, and the child links. All business rules of the collection graph are here.
 * <ul>
 * <li><b>Existence:</b> every read goes through the {@code CollectionRepository} methods that take the
 * {@link SessionContext} (the existence rule, {@code VisibilitySpecs.collectionVisibleTo}); an id the session can't see
 * answers like an unknown id: {@link NotFoundException} in a path, 400 {@code parentIds[n]} / {@code childIds[n]} "is
 * not a collection" and {@code entryIds[n]} "is not an entry" in a body. Nothing ever says "hidden" or "already
 * there": names aren't unique, adding a link twice changes nothing.</li>
 * <li><b>Loops</b> are refused on the full graph in both modes ({@code CollectionRepository.reaches}, residual risk 10)
 * with the same 400 text, under the collections' advisory lock ({@code CollectionReachRepository.lock}, the first
 * statement of every write), so two concurrent writes can't together build a loop.</li>
 * <li><b>The reach table</b> is rebuilt in the same transaction after every change of links and hidden flags
 * ({@code CollectionReachRepository.rebuild}).</li>
 * <li><b>Top level</b> is stored and never set by the user: created without parents → true, with parents → false;
 * added to a parent → false (it moves in); a collection that a removal leaves without a parent the session sees →
 * true (in normal mode with hidden or invisible parents left, the rescue); and at the end of every write every
 * collection without any parent → true ({@code CollectionReachRepository.markParentlessTopLevel}).</li>
 * <li><b>The removal rule:</b> a collection a removal took something from that is left without a member the session
 * sees no longer exists for it, and is deleted by the delete rules (plan.md → Feature 20, "Deleting": a hard delete, or
 * in normal mode with hidden content the strip and hide), and the same check runs for its parents, upward.</li>
 * <li><b>Hidden:</b> the own flag is set only by full mode (the mapper passes {@code hidden} on for full sessions only,
 * and the service ignores it for others); normal-mode edits never touch what normal mode can't see: a
 * {@code parentIds} edit replaces only the parents that exist for the session.</li>
 * </ul>
 */
@Service
@Transactional
public class CollectionService {

	static final int MAX_NAME = 100;

	static final int MAX_DESCRIPTION = 2000;

	static final int MAX_PARENTS = 50;

	static final int MAX_MEMBERS = 200;

	/** {@code collectionIds} on an entry create (plan.md → Feature 20, "Endpoints"). */
	static final int MAX_ENTRY_COLLECTIONS = 20;

	static final String LOOP = "would put the collection inside itself";

	static final String NOT_A_COLLECTION = "is not a collection";

	static final String NOT_AN_ENTRY = "is not an entry";

	private final CollectionRepository collections;

	private final CollectionChildRepository links;

	private final CollectionMemberRepository members;

	private final CollectionReachRepository maintenance;

	private final EntryRepository entries;

	public CollectionService(CollectionRepository collections, CollectionChildRepository links,
			CollectionMemberRepository members, CollectionReachRepository maintenance, EntryRepository entries) {
		this.collections = collections;
		this.links = links;
		this.members = members;
		this.maintenance = maintenance;
		this.entries = entries;
	}

	/** Every collection that exists for the session, flat, by name ignoring case, then id. */
	@Transactional(readOnly = true)
	public List<CollectionInfo> list(SessionContext ctx) {
		return collections.summarize(ctx, collections.findAllVisible(ctx));
	}

	/** One collection's page: the collection, its existing parents and children, its live entries the session sees. */
	@Transactional(readOnly = true)
	public CollectionDetail get(SessionContext ctx, UUID id) {
		EntryCollection collection = collections.find(ctx, id).orElseThrow(NotFoundException::new);
		List<EntryCollection> shown = new ArrayList<>();
		shown.add(collection);
		shown.addAll(collections.childrenOf(ctx, id));
		List<CollectionInfo> infos = collections.summarize(ctx, shown);
		return new CollectionDetail(infos.getFirst(), collections.visibleParentsOf(ctx, id),
				infos.subList(1, infos.size()), members.entryIdsOf(ctx, id));
	}

	/**
	 * Creates a collection with its first members (at least one entry or sub-collection, each one the session sees) and
	 * puts it into the given parents. Top level when it has no parents; its new sub-collections move in (no longer top
	 * level). In normal mode it is never hidden.
	 */
	public CollectionInfo create(SessionContext ctx, NewCollection input) {
		maintenance.lock();
		Map<String, String> errors = new LinkedHashMap<>();
		String name = name(input.name(), errors);
		String description = description(input.description(), errors);
		List<Indexed<EntryCollection>> parents = resolve("parentIds", input.parentIds(), MAX_PARENTS, "collections",
				id -> collections.find(ctx, id), NOT_A_COLLECTION, errors);
		List<Indexed<EntryCollection>> children = resolve("childIds", input.childIds(), MAX_MEMBERS, "collections",
				id -> collections.find(ctx, id), NOT_A_COLLECTION, errors);
		List<Indexed<Entry>> memberEntries = resolve("entryIds", input.entryIds(), MAX_MEMBERS, "entries",
				id -> entries.findLive(ctx, id), NOT_AN_ENTRY, errors);
		if (isEmpty(input.entryIds()) && isEmpty(input.childIds())) {
			errors.put("members", "add at least one entry or collection");
		}
		// the new collection sits between its parents and its children: a child that reaches a parent closes a loop
		for (Indexed<EntryCollection> child : children) {
			for (Indexed<EntryCollection> parent : parents) {
				if (collections.reaches(ctx, child.value().getId(), parent.value().getId())) {
					errors.putIfAbsent("childIds[" + child.index() + "]", LOOP);
				}
			}
		}
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
		boolean hidden = ctx.fullAccess() && Boolean.TRUE.equals(input.hidden());
		EntryCollection created = collections.save(new EntryCollection(name, description, hidden, parents.isEmpty()));
		for (Indexed<EntryCollection> parent : parents) {
			links.save(new CollectionChild(parent.value().getId(), created.getId()));
		}
		for (Indexed<EntryCollection> child : children) {
			links.save(new CollectionChild(created.getId(), child.value().getId()));
			child.value().setTopLevel(false);
		}
		for (Indexed<Entry> entry : memberEntries) {
			members.save(new CollectionMember(created.getId(), entry.value().getId()));
		}
		settle(ctx, List.of(), List.of());
		return info(ctx, created.getId());
	}

	/**
	 * Edits a collection's own fields and parents; only what {@code edit} carries changes. {@code parentIds} is the set
	 * of parents the session sees afterwards: parents that exist for the session and are not in it are unlinked (a
	 * removal: the collection gets the rescue, the parents the removal rule), new ones are linked (the collection moves
	 * in: no longer top level); hidden and invisible parent links stay.
	 */
	public CollectionInfo update(SessionContext ctx, UUID id, CollectionEdit edit) {
		maintenance.lock();
		EntryCollection collection = collections.find(ctx, id).orElseThrow(NotFoundException::new);
		Map<String, String> errors = new LinkedHashMap<>();
		String name = edit.nameSet() ? name(edit.name(), errors) : null;
		String description = edit.descriptionSet() ? description(edit.description(), errors) : null;
		List<Indexed<EntryCollection>> parents = edit.parentIds() == null ? null
				: resolve("parentIds", edit.parentIds(), MAX_PARENTS, "collections", pid -> collections.find(ctx, pid),
						NOT_A_COLLECTION, errors);
		List<EntryCollection> current = collections.visibleParentsOf(ctx, id);
		Set<UUID> currentIds = ids(current);
		if (parents != null) {
			for (Indexed<EntryCollection> parent : parents) {
				// a new parent the collection already reaches (itself included) would close a loop
				if (!currentIds.contains(parent.value().getId())
						&& collections.reaches(ctx, id, parent.value().getId())) {
					errors.put("parentIds[" + parent.index() + "]", LOOP);
				}
			}
		}
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
		if (edit.nameSet()) {
			collection.setName(name);
		}
		if (edit.descriptionSet()) {
			collection.setDescription(description);
		}
		if (ctx.fullAccess() && edit.hidden() != null) {
			collection.setHidden(edit.hidden());
		}
		List<EntryCollection> leftParents = new ArrayList<>();
		if (parents != null) {
			Set<UUID> wanted = new HashSet<>();
			parents.forEach(p -> wanted.add(p.value().getId()));
			for (EntryCollection parent : current) {
				if (!wanted.contains(parent.getId())) {
					links.unlink(ctx, parent, collection);
					leftParents.add(parent);
				}
			}
			boolean movedIn = false;
			for (Indexed<EntryCollection> parent : parents) {
				if (!currentIds.contains(parent.value().getId())) {
					links.save(new CollectionChild(parent.value().getId(), id));
					movedIn = true;
				}
			}
			if (movedIn) {
				collection.setTopLevel(false);
			}
		}
		settle(ctx, leftParents, leftParents.isEmpty() ? List.of() : List.of(collection));
		return info(ctx, id);
	}

	/**
	 * Puts {@code childId} into {@code parentId} (both must exist for the session, else a bare 404). A link that is
	 * already there changes nothing; a link that would close a loop (the child reaches the parent on the full graph,
	 * itself included) is 400 {@code child}. The child moves in: no longer top level.
	 */
	public void addChild(SessionContext ctx, UUID parentId, UUID childId) {
		maintenance.lock();
		EntryCollection parent = collections.find(ctx, parentId).orElseThrow(NotFoundException::new);
		EntryCollection child = collections.find(ctx, childId).orElseThrow(NotFoundException::new);
		if (links.linked(ctx, parent, child)) {
			return;
		}
		if (collections.reaches(ctx, childId, parentId)) {
			throw new FieldValidationException("child", LOOP);
		}
		links.save(new CollectionChild(parentId, childId));
		child.setTopLevel(false);
		settle(ctx, List.of(), List.of());
	}

	/**
	 * Takes {@code childId} out of {@code parentId} (both must exist for the session, else a bare 404; no link changes
	 * nothing). The child stays in its other parents or moves to the top level (also, in normal mode, when only hidden
	 * or invisible parents are left: the rescue); the parent is deleted by the removal rule when it is left without a
	 * member the session sees, and so on upward.
	 */
	public void removeChild(SessionContext ctx, UUID parentId, UUID childId) {
		maintenance.lock();
		EntryCollection parent = collections.find(ctx, parentId).orElseThrow(NotFoundException::new);
		EntryCollection child = collections.find(ctx, childId).orElseThrow(NotFoundException::new);
		if (!links.linked(ctx, parent, child)) {
			return;
		}
		links.unlink(ctx, parent, child);
		settle(ctx, List.of(parent), List.of(child));
	}

	/**
	 * Deletes the collection (it must exist for the session, else a bare 404) by the delete rules (plan.md → Feature
	 * 20, "Deleting"): a hard delete, or in normal mode with hidden content the strip and hide. Its entries stay in the
	 * library, its sub-collections in their other parents or at the top level; a parent it leaves without a member the
	 * session sees goes by the removal rule, upward.
	 */
	public void delete(SessionContext ctx, UUID id) {
		maintenance.lock();
		EntryCollection collection = collections.find(ctx, id).orElseThrow(NotFoundException::new);
		settle(ctx, deleteByRules(ctx, collection), List.of());
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Member entries
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Puts the entry into the collection: both must exist for the session (a live entry it sees, hidden ones only in
	 * full mode), else a bare 404. An entry that is already in it changes nothing.
	 */
	public void addEntry(SessionContext ctx, UUID id, UUID entryId) {
		maintenance.lock();
		EntryCollection collection = collections.find(ctx, id).orElseThrow(NotFoundException::new);
		Entry entry = entries.findLive(ctx, entryId).orElseThrow(NotFoundException::new);
		if (!members.linked(ctx, collection, entry)) {
			members.save(new CollectionMember(collection.getId(), entry.getId()));
		}
	}

	/**
	 * Puts several entries into the collection (it must exist for the session, else a bare 404): 1 to 200 live entries
	 * the session sees; an id it can't use is 400 {@code entryIds[n]} "is not an entry" and nothing is added. Entries
	 * already in it, and the same id twice, change nothing.
	 */
	public void addEntries(SessionContext ctx, UUID id, List<UUID> entryIds) {
		maintenance.lock();
		EntryCollection collection = collections.find(ctx, id).orElseThrow(NotFoundException::new);
		Map<String, String> errors = new LinkedHashMap<>();
		if (isEmpty(entryIds)) {
			errors.put("entryIds", "add at least one entry");
		}
		List<Indexed<Entry>> found = resolve("entryIds", entryIds, MAX_MEMBERS, "entries",
				entryId -> entries.findLive(ctx, entryId), NOT_AN_ENTRY, errors);
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
		for (Indexed<Entry> entry : found) {
			if (!members.linked(ctx, collection, entry.value())) {
				members.save(new CollectionMember(collection.getId(), entry.value().getId()));
			}
		}
	}

	/**
	 * Takes the entry out of the collection: both must exist for the session, else a bare 404; an entry that is not in
	 * it changes nothing. The collection is deleted by the removal rule when it is left without a member the session
	 * sees (in normal mode with hidden content left: the strip and hide), and so on upward.
	 */
	public void removeEntry(SessionContext ctx, UUID id, UUID entryId) {
		maintenance.lock();
		EntryCollection collection = collections.find(ctx, id).orElseThrow(NotFoundException::new);
		Entry entry = entries.findLive(ctx, entryId).orElseThrow(NotFoundException::new);
		if (!members.linked(ctx, collection, entry)) {
			return;
		}
		members.unlink(ctx, collection, entry);
		settle(ctx, List.of(collection), List.of());
	}

	/**
	 * The collections that exist for the session and directly hold the entry, by name (the entry page's Collections
	 * tab): the entry must be a live entry the session sees, else a bare 404. Empty alike for no collections and only
	 * ones the session can't see.
	 */
	@Transactional(readOnly = true)
	public List<CollectionInfo> ofEntry(SessionContext ctx, UUID entryId) {
		entries.findLive(ctx, entryId).orElseThrow(NotFoundException::new);
		return collections.summarize(ctx, collections.collectionsOfEntry(ctx, entryId));
	}

	/**
	 * Checks that the collection exists for the session (before {@code EntryService} pages its entries like the
	 * library), else a bare 404.
	 */
	@Transactional(readOnly = true)
	public void requireExisting(SessionContext ctx, UUID id) {
		collections.find(ctx, id).orElseThrow(NotFoundException::new);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// For the entry services: collectionIds on create, permanent deletes
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * The new entry's {@code collectionIds} (create only, at most 20), resolved before the entry is written: an id the
	 * session can't use (unknown, or not existing for it) is {@code collectionIds[n]} "is not a collection" in
	 * {@code errors}, beside the entry's other field errors. Takes the collections' lock when there are any, so they
	 * can't go away before {@link #addNewEntry} links them in the same transaction.
	 */
	public List<EntryCollection> resolveForNewEntry(SessionContext ctx, List<UUID> collectionIds,
			Map<String, String> errors) {
		if (isEmpty(collectionIds)) {
			return List.of();
		}
		maintenance.lock();
		return resolve("collectionIds", collectionIds, MAX_ENTRY_COLLECTIONS, "collections",
				cid -> collections.find(ctx, cid), NOT_A_COLLECTION, errors)
			.stream()
			.map(Indexed::value)
			.toList();
	}

	/** Links the just-saved {@code entry} into the collections {@link #resolveForNewEntry} returned. */
	public void addNewEntry(SessionContext ctx, Entry entry, List<EntryCollection> into) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		for (EntryCollection collection : into) {
			members.save(new CollectionMember(collection.getId(), entry.getId()));
		}
	}

	/**
	 * Runs a permanent delete of entries in the trash ({@code delete}: the entry {@code entryId}, or with null Empty
	 * trash) and then applies the removal rule to the collections the session can reach that held one of them (their
	 * memberships go with the entries by the cascade): a collection left without a member the session sees is deleted
	 * by the delete rules, upward. Moving to the trash and restoring keep memberships and are not removals.
	 */
	public void deleteFromTrash(SessionContext ctx, UUID entryId, Runnable delete) {
		maintenance.lock();
		List<EntryCollection> held = collections.reachableHoldersOfTrashed(ctx, entryId);
		delete.run();
		settle(ctx, held, List.of());
	}

	// -----------------------------------------------------------------------------------------------------------------
	// After every write
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * The end of every write: the reach table rebuilt, the rescue for the collections that lost a parent the session
	 * saw ({@code leftChildren}, which existed for it), the removal rule for the collections that lost a member
	 * ({@code tookFrom}), and the top-level invariant. Clears the persistence context (the last statement bypasses it),
	 * so the caller reads its answer afterwards.
	 */
	private void settle(SessionContext ctx, Collection<EntryCollection> tookFrom,
			Collection<EntryCollection> leftChildren) {
		maintenance.rebuild();
		leftChildren.forEach(child -> rescue(ctx, child));
		removalRule(ctx, tookFrom);
		maintenance.markParentlessTopLevel();
	}

	/**
	 * A collection that existed for the session and has lost a parent: when no parent it sees is left, it moves to the
	 * top level, so it stays as the delete rule promises instead of vanishing. In full mode every parent of an existing
	 * collection exists, so that is "no parent left"; in normal mode hidden and invisible parents may be left (the
	 * rescue: full mode then sees it at the top level and still under them).
	 */
	private void rescue(SessionContext ctx, EntryCollection child) {
		if (collections.visibleParentsOf(ctx, child.getId()).isEmpty()) {
			child.setTopLevel(true);
		}
	}

	/**
	 * The removal rule (plan.md → Feature 20, "Members, removing the last one"): every collection of {@code tookFrom}
	 * that no longer exists for the session (it has no member left the session sees; its parents and flag didn't
	 * change) is deleted by the delete rules, and then the same check runs for the parents it was taken out of. A
	 * collection that loses several members along the way is checked again each time.
	 */
	private void removalRule(SessionContext ctx, Collection<EntryCollection> tookFrom) {
		Deque<EntryCollection> check = new ArrayDeque<>(tookFrom);
		Set<UUID> deleted = new HashSet<>();
		while (!check.isEmpty()) {
			EntryCollection collection = check.poll();
			if (deleted.contains(collection.getId()) || collections.find(ctx, collection.getId()).isPresent()) {
				continue;
			}
			check.addAll(deleteByRules(ctx, collection));
			deleted.add(collection.getId());
		}
	}

	/**
	 * Deletes {@code collection} by the delete rules (plan.md → Feature 20, "Deleting") and answers the parents it was
	 * taken out of that the session can reach (for the removal rule: also those that vanish with it). Without content
	 * the session can't see, a hard delete: memberships and links go by the cascade, entries stay, sub-collections stay
	 * in their other parents or move to the top level. In normal mode with hidden content ({@code hasContentHiddenFrom})
	 * the strip and hide: its memberships of visible entries (live or in the trash) and its links to non-hidden children
	 * and to the parents the session can reach are removed and it is hidden; the hidden members, the links to hidden children and to invisible
	 * parents stay, so normal mode sees exactly a delete. The rescue runs for its children that existed for the session.
	 */
	private List<EntryCollection> deleteByRules(SessionContext ctx, EntryCollection collection) {
		List<EntryCollection> parents = collections.reachableParentsOf(ctx, collection.getId());
		List<EntryCollection> children = collections.childrenOf(ctx, collection.getId());
		if (collections.hasContentHiddenFrom(ctx, collection)) {
			members.removeVisibleMembers(ctx, collection);
			links.unlinkChildrenNotHidden(ctx, collection);
			links.unlinkFromVisibleParents(ctx, collection);
			collection.setHidden(true);
		}
		else {
			collections.remove(ctx, collection);
		}
		maintenance.rebuild();
		children.forEach(child -> rescue(ctx, child));
		return parents;
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checks
	// -----------------------------------------------------------------------------------------------------------------

	/** A collection that exists for the session, as it sees it. */
	private CollectionInfo info(SessionContext ctx, UUID id) {
		EntryCollection collection = collections.find(ctx, id).orElseThrow(NotFoundException::new);
		return collections.summarize(ctx, List.of(collection)).getFirst();
	}

	/** The name trimmed, 1 to 100 characters. */
	private static String name(String raw, Map<String, String> errors) {
		String name = raw == null ? "" : raw.strip();
		if (name.isEmpty()) {
			errors.put("name", "is required");
		}
		else if (name.length() > MAX_NAME) {
			errors.put("name", "must be at most " + MAX_NAME + " characters");
		}
		return name;
	}

	/** The description trimmed, blank = none, at most 2000 characters. */
	private static String description(String raw, Map<String, String> errors) {
		String description = raw == null ? null : raw.strip();
		if (description != null && description.isEmpty()) {
			return null;
		}
		if (description != null && description.length() > MAX_DESCRIPTION) {
			errors.put("description", "must be at most " + MAX_DESCRIPTION + " characters");
		}
		return description;
	}

	/**
	 * The ids of a request list resolved through a {@code ctx} lookup, each once (the first position wins); an id the
	 * lookup doesn't find (unknown, or one the session can't see: the same answer) is {@code key[n]} {@code notFound}. A
	 * list longer than {@code max} is {@code key} "at most …" and not looked up at all.
	 */
	private static <T> List<Indexed<T>> resolve(String key, List<UUID> ids, int max, String what,
			Function<UUID, Optional<T>> lookup, String notFound, Map<String, String> errors) {
		List<Indexed<T>> result = new ArrayList<>();
		if (ids == null) {
			return result;
		}
		if (ids.size() > max) {
			errors.put(key, "must have at most " + max + " " + what);
			return result;
		}
		Set<UUID> seen = new LinkedHashSet<>();
		for (int i = 0; i < ids.size(); i++) {
			UUID id = ids.get(i);
			if (id != null && !seen.add(id)) {
				continue;
			}
			Optional<T> found = id == null ? Optional.empty() : lookup.apply(id);
			if (found.isEmpty()) {
				errors.put(key + "[" + i + "]", notFound);
			}
			else {
				result.add(new Indexed<>(i, found.get()));
			}
		}
		return result;
	}

	private static boolean isEmpty(List<?> list) {
		return list == null || list.isEmpty();
	}

	private static Set<UUID> ids(List<EntryCollection> collections) {
		Set<UUID> ids = new HashSet<>();
		collections.forEach(c -> ids.add(c.getId()));
		return ids;
	}

	/** A resolved request item and its position in the request list (for the error key). */
	private record Indexed<T>(int index, T value) {
	}

}
