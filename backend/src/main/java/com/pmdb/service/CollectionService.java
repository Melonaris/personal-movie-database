package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.HideConflictException;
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
 * edit of the own fields and the parents, the child links, the member entries and the delete. All business rules of
 * the collection graph are here.
 * <ul>
 * <li><b>Existence:</b> every read goes through the {@code CollectionRepository} methods that take the
 * {@link SessionContext} (the existence rule, {@code VisibilitySpecs.collectionVisibleTo}); an id the session can't see
 * answers like an unknown id: {@link NotFoundException} in a path, 400 {@code parentIds[n]} / {@code childIds[n]} "is
 * not a collection" and {@code entryIds[n]} "is not an entry" in a body. Nothing ever says "hidden" or "already
 * there" to normal mode: names aren't unique, adding a link twice changes nothing.</li>
 * <li><b>Hidden and normal collections kept apart</b> (decision 4): the flag is chosen at creation (full mode only)
 * and never changes; a link only joins two collections of the same flag ({@link #MIXED}; the database's foreign keys
 * refuse it too) and a normal collection holds no hidden entry ({@link #HIDDEN_ENTRY}). These refusals only reach full
 * mode: normal mode can't name anything hidden. A full-mode hide of an entry that is in normal collections is
 * {@link HideConflictException} unless forced ({@link #beforeHiding}).</li>
 * <li><b>Loops</b> are refused on the reach table with the same 400 text in both modes, under the collections'
 * advisory lock ({@code CollectionReachRepository.lock}, the first statement of every write), so two concurrent writes
 * can't together build a loop. A loop runs through collections of one flag only.</li>
 * <li><b>The reach table</b> is rebuilt in the same transaction after every change of links and every delete
 * ({@code CollectionReachRepository.rebuild}).</li>
 * <li><b>Top level</b> is not stored: a collection without parents is at the top level.</li>
 * <li><b>The removal rule</b> (decision 5): a collection a removal took something from that is left empty (no live
 * entry within, on the whole graph: {@code CollectionRepository.isEmpty}) is deleted, and the same check runs for all
 * its parents, upward, whichever mode caused it. A delete is always a hard delete: entries stay in the library,
 * sub-collections in their other parents or at the top level.</li>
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

	/** A link between a hidden and a normal collection (full mode only: normal mode can't name a hidden one). */
	static final String MIXED = "can't be linked: one is hidden and the other is not";

	/** A hidden entry for a normal collection (full mode only). */
	static final String HIDDEN_ENTRY = "is hidden; only a hidden collection can hold it";

	/** A normal collection in the {@code collectionIds} of an entry created hidden (full mode only). */
	static final String NOT_HIDDEN = "is not hidden, so it can't hold a hidden entry";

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

	/** One collection's page: the collection, its parents and existing children, its live entries the session sees. */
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
	 * Creates a collection with its first members (at least one entry or sub-collection, each one the session sees and
	 * fitting the flag) and puts it into the given parents (of the same flag). Hidden only when a full session asks;
	 * the flag never changes afterwards. Its new sub-collections move in (no longer at the top level).
	 */
	public CollectionInfo create(SessionContext ctx, NewCollection input) {
		maintenance.lock();
		boolean hidden = ctx.fullAccess() && Boolean.TRUE.equals(input.hidden());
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
		parents.stream().filter(p -> p.value().isHidden() != hidden).forEach(p -> errors.put(p.key("parentIds"), MIXED));
		children.stream().filter(c -> c.value().isHidden() != hidden).forEach(c -> errors.put(c.key("childIds"), MIXED));
		memberEntries.stream()
			.filter(e -> !hidden && e.value().isHidden())
			.forEach(e -> errors.put(e.key("entryIds"), HIDDEN_ENTRY));
		// the new collection sits between its parents and its children: a child that reaches a parent closes a loop
		for (Indexed<EntryCollection> child : children) {
			for (Indexed<EntryCollection> parent : parents) {
				if (collections.reaches(ctx, child.value().getId(), parent.value().getId())) {
					errors.putIfAbsent(child.key("childIds"), LOOP);
				}
			}
		}
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
		EntryCollection created = collections.save(new EntryCollection(name, description, hidden));
		for (Indexed<EntryCollection> parent : parents) {
			links.save(CollectionChild.between(parent.value(), created));
		}
		for (Indexed<EntryCollection> child : children) {
			links.save(CollectionChild.between(created, child.value()));
		}
		for (Indexed<Entry> entry : memberEntries) {
			members.save(new CollectionMember(created.getId(), entry.value().getId()));
		}
		settle(ctx, List.of());
		return info(ctx, created.getId());
	}

	/**
	 * Edits a collection's own fields and parents; only what {@code edit} carries changes (never the hidden flag).
	 * {@code parentIds} is the set of parents afterwards (the session sees all parents of a collection that exists for
	 * it): parents not in it are unlinked (a removal: the removal rule for them), new ones (of the collection's flag,
	 * else 400 {@code parentIds[n]}) are linked and the collection moves in.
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
				if (currentIds.contains(parent.value().getId())) {
					continue;
				}
				if (parent.value().isHidden() != collection.isHidden()) {
					errors.put(parent.key("parentIds"), MIXED);
				}
				else if (collections.reaches(ctx, id, parent.value().getId())) {
					// a new parent the collection already reaches (itself included) would close a loop
					errors.put(parent.key("parentIds"), LOOP);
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
			for (Indexed<EntryCollection> parent : parents) {
				if (!currentIds.contains(parent.value().getId())) {
					links.save(CollectionChild.between(parent.value(), collection));
				}
			}
		}
		settle(ctx, leftParents);
		return info(ctx, id);
	}

	/**
	 * Puts {@code childId} into {@code parentId} (both must exist for the session, else a bare 404). A link that is
	 * already there changes nothing; a hidden and a normal collection can't be linked (400 {@code child}, full mode
	 * only); a link that would close a loop (the child reaches the parent, itself included) is 400 {@code child}. The
	 * child moves in: no longer at the top level.
	 */
	public void addChild(SessionContext ctx, UUID parentId, UUID childId) {
		maintenance.lock();
		EntryCollection parent = collections.find(ctx, parentId).orElseThrow(NotFoundException::new);
		EntryCollection child = collections.find(ctx, childId).orElseThrow(NotFoundException::new);
		if (links.linked(ctx, parent, child)) {
			return;
		}
		if (parent.isHidden() != child.isHidden()) {
			throw new FieldValidationException("child", MIXED);
		}
		if (collections.reaches(ctx, childId, parentId)) {
			throw new FieldValidationException("child", LOOP);
		}
		links.save(CollectionChild.between(parent, child));
		settle(ctx, List.of());
	}

	/**
	 * Takes {@code childId} out of {@code parentId} (both must exist for the session, else a bare 404; no link changes
	 * nothing). The child stays in its other parents or moves to the top level; the parent is deleted by the removal
	 * rule when it is left empty, and so on upward.
	 */
	public void removeChild(SessionContext ctx, UUID parentId, UUID childId) {
		maintenance.lock();
		EntryCollection parent = collections.find(ctx, parentId).orElseThrow(NotFoundException::new);
		EntryCollection child = collections.find(ctx, childId).orElseThrow(NotFoundException::new);
		if (!links.linked(ctx, parent, child)) {
			return;
		}
		links.unlink(ctx, parent, child);
		settle(ctx, List.of(parent));
	}

	/**
	 * Deletes the collection (it must exist for the session, else a bare 404), always a hard delete (plan.md → Feature
	 * 20, "Deleting"): its entries stay in the library, its sub-collections in their other parents or at the top level;
	 * a parent it leaves empty goes by the removal rule, upward.
	 */
	public void delete(SessionContext ctx, UUID id) {
		maintenance.lock();
		EntryCollection collection = collections.find(ctx, id).orElseThrow(NotFoundException::new);
		settle(ctx, remove(ctx, collection));
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Member entries
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Puts the entry into the collection: both must exist for the session (a live entry it sees, hidden ones only in
	 * full mode), else a bare 404; a hidden entry only into a hidden collection (400 {@code entry}, full mode only). An
	 * entry that is already in it changes nothing.
	 */
	public void addEntry(SessionContext ctx, UUID id, UUID entryId) {
		maintenance.lock();
		EntryCollection collection = collections.find(ctx, id).orElseThrow(NotFoundException::new);
		Entry entry = entries.findLive(ctx, entryId).orElseThrow(NotFoundException::new);
		if (entry.isHidden() && !collection.isHidden()) {
			throw new FieldValidationException("entry", HIDDEN_ENTRY);
		}
		if (!members.linked(ctx, collection, entry)) {
			members.save(new CollectionMember(collection.getId(), entry.getId()));
		}
	}

	/**
	 * Puts several entries into the collection (it must exist for the session, else a bare 404): 1 to 200 live entries
	 * the session sees; an id it can't use is 400 {@code entryIds[n]} "is not an entry", a hidden entry for a normal
	 * collection {@code entryIds[n]} (full mode only), and nothing is added. Entries already in it, and the same id
	 * twice, change nothing.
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
		found.stream()
			.filter(e -> e.value().isHidden() && !collection.isHidden())
			.forEach(e -> errors.put(e.key("entryIds"), HIDDEN_ENTRY));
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
	 * it changes nothing. The collection is deleted by the removal rule when it is left empty, and so on upward.
	 */
	public void removeEntry(SessionContext ctx, UUID id, UUID entryId) {
		maintenance.lock();
		EntryCollection collection = collections.find(ctx, id).orElseThrow(NotFoundException::new);
		Entry entry = entries.findLive(ctx, entryId).orElseThrow(NotFoundException::new);
		if (!members.linked(ctx, collection, entry)) {
			return;
		}
		members.unlink(ctx, collection, entry);
		settle(ctx, List.of(collection));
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
	// For the entry services: collectionIds on create, hiding an entry, permanent deletes
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * The new entry's {@code collectionIds} (create only, at most 20), resolved before the entry is written: an id the
	 * session can't use (unknown, or not existing for it) is {@code collectionIds[n]} "is not a collection", and for an
	 * entry created {@code hidden} a normal collection is {@code collectionIds[n]} "is not hidden, so it can't hold a
	 * hidden entry" (full mode only), in {@code errors} beside the entry's other field errors. Takes the collections'
	 * lock when there are any, so they can't go away before {@link #addNewEntry} links them in the same transaction.
	 */
	public List<EntryCollection> resolveForNewEntry(SessionContext ctx, List<UUID> collectionIds, boolean hidden,
			Map<String, String> errors) {
		if (isEmpty(collectionIds)) {
			return List.of();
		}
		maintenance.lock();
		List<Indexed<EntryCollection>> found = resolve("collectionIds", collectionIds, MAX_ENTRY_COLLECTIONS,
				"collections", cid -> collections.find(ctx, cid), NOT_A_COLLECTION, errors);
		found.stream()
			.filter(c -> hidden && !c.value().isHidden())
			.forEach(c -> errors.put(c.key("collectionIds"), NOT_HIDDEN));
		return found.stream().map(Indexed::value).toList();
	}

	/** Links the just-saved {@code entry} into the collections {@link #resolveForNewEntry} returned. */
	public void addNewEntry(SessionContext ctx, Entry entry, List<EntryCollection> into) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		for (EntryCollection collection : into) {
			members.save(new CollectionMember(collection.getId(), entry.getId()));
		}
	}

	/**
	 * Called by {@code EntryService} before a full session hides the live, not yet hidden {@code entry} (plan.md →
	 * Feature 20, "Hiding an entry that is in collections"): hidden content only goes into hidden collections. When the
	 * entry is directly in normal collections, without {@code force} the hide is refused with
	 * {@link HideConflictException} (409, naming them, nothing changes); with {@code force} the entry is taken out of
	 * all of them (a removal: the collections it leaves empty are deleted, upward) and the caller then hides it in the
	 * same transaction. The hidden collections holding it keep it. Does nothing for a normal session (it can't hide).
	 */
	public void beforeHiding(SessionContext ctx, Entry entry, boolean force) {
		if (!ctx.fullAccess()) {
			return;
		}
		maintenance.lock();
		List<EntryCollection> normal = collections.collectionsOfEntry(ctx, entry.getId())
			.stream()
			.filter(c -> !c.isHidden())
			.toList();
		if (normal.isEmpty()) {
			return;
		}
		if (!force) {
			throw new HideConflictException(
					normal.stream().map(c -> new HideConflictException.Holder(c.getId(), c.getName())).toList());
		}
		for (EntryCollection collection : normal) {
			members.unlink(ctx, collection, entry);
		}
		settle(ctx, normal);
	}

	/**
	 * Runs a permanent delete of entries in the trash ({@code delete}: the entry {@code entryId}, or with null Empty
	 * trash) and then applies the removal rule to every collection that held one of them, hidden ones included (their
	 * memberships go with the entries by the cascade): a collection left empty is deleted, upward, whichever mode
	 * deletes. Moving to the trash and restoring keep memberships and are not removals.
	 */
	public void deleteFromTrash(SessionContext ctx, UUID entryId, Runnable delete) {
		maintenance.lock();
		List<EntryCollection> held = collections.holdersOfTrashed(ctx, entryId);
		delete.run();
		settle(ctx, held);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// After every write
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * The end of every write: the reach table rebuilt, then the removal rule for the collections that lost a member or
	 * a child ({@code tookFrom}).
	 */
	private void settle(SessionContext ctx, Collection<EntryCollection> tookFrom) {
		maintenance.rebuild();
		removalRule(ctx, tookFrom);
	}

	/**
	 * The removal rule (plan.md → Feature 20, decision 5, "Removing the last content deletes the collection"): every
	 * collection of {@code tookFrom} that is left empty (no live entry within, on the whole graph, so whichever mode
	 * caused it) is deleted, and then the same check runs for all its parents. A collection that loses several members
	 * along the way is checked again each time.
	 */
	private void removalRule(SessionContext ctx, Collection<EntryCollection> tookFrom) {
		Deque<EntryCollection> check = new ArrayDeque<>(tookFrom);
		Set<UUID> deleted = new HashSet<>();
		while (!check.isEmpty()) {
			EntryCollection collection = check.poll();
			if (deleted.contains(collection.getId()) || !collections.isEmpty(ctx, collection.getId())) {
				continue;
			}
			check.addAll(remove(ctx, collection));
			deleted.add(collection.getId());
		}
	}

	/**
	 * Deletes {@code collection} (a hard delete: memberships, links and reach rows go by the cascade, entries stay,
	 * sub-collections stay in their other parents or are at the top level) and answers all the parents it was taken out
	 * of, for the removal rule.
	 */
	private List<EntryCollection> remove(SessionContext ctx, EntryCollection collection) {
		List<EntryCollection> parents = collections.parentsOf(ctx, collection.getId());
		collections.remove(ctx, collection);
		maintenance.rebuild();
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

	/** The name trimmed, 1 to 100 characters (errors keyed {@code name}; also the import's check). */
	static String name(String raw, Map<String, String> errors) {
		String name = raw == null ? "" : raw.strip();
		if (name.isEmpty()) {
			errors.put("name", "is required");
		}
		else if (name.length() > MAX_NAME) {
			errors.put("name", "must be at most " + MAX_NAME + " characters");
		}
		return name;
	}

	/**
	 * The description trimmed, blank = none, at most 2000 characters (errors keyed {@code description}; also the
	 * import's check).
	 */
	static String description(String raw, Map<String, String> errors) {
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

		/** The error key of this item in the request list {@code list}, e.g. {@code parentIds[2]}. */
		String key(String list) {
			return list + "[" + index + "]";
		}

	}

}
