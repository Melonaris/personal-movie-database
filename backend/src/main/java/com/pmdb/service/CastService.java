package com.pmdb.service;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.CastPick;
import com.pmdb.model.NewRole;
import com.pmdb.model.ResolvedRole;
import com.pmdb.model.RoleChange;
import com.pmdb.model.SessionContext;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.CastMember;
import com.pmdb.model.TmdbValues.Role;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Person;
import com.pmdb.model.enums.EntryType;
import com.pmdb.repository.CastRoleRepository;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.PersonRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * An entry's cast (plan.md → Feature 5, step 13): its roles (list, edit, remove, add by hand), and the roles picked
 * from TMDB ({@code addCast}), which {@link EntryService} resolves before it writes anything and attaches after the
 * entry is saved.
 * <p>
 * Hidden mode: roles are only ever reached through {@code CastRoleRepository}'s session methods, so normal mode never
 * lists, changes or removes a hidden actor's role (a 404 like a nonexistent one). TMDB actors are linked by TMDB person
 * id <i>whether hidden or not</i> ({@code PersonRepository.findForLinking}), so there is never a visible duplicate of
 * a hidden actor (residual risks 4 and 7); a pick the entry already has (same actor, same character) is skipped
 * silently.
 * <p>
 * Depends on no other service but {@link TmdbTitles}, so {@code EntryService} and {@code TmdbService} can use it; it
 * loads entries through the repository itself.
 */
@Service
@Transactional
public class CastService {

	/** How many actors the preview and the comparison screen offer (plan.md: the first 20 by billing order). */
	public static final int SHOWN_ACTORS = 20;

	/** The longest character text ({@code entry_cast} CHECK). */
	public static final int MAX_CHARACTER = 200;

	/** The longest actor name ({@code person} CHECK). */
	public static final int MAX_NAME = 300;

	private final EntryRepository entries;

	private final CastRoleRepository roles;

	private final PersonRepository people;

	private final TmdbTitles titles;

	public CastService(EntryRepository entries, CastRoleRepository roles, PersonRepository people, TmdbTitles titles) {
		this.entries = entries;
		this.roles = roles;
		this.people = people;
		this.titles = titles;
	}

	// -----------------------------------------------------------------------------------------------------------------
	// The entry page: list, edit, remove, add by hand
	// -----------------------------------------------------------------------------------------------------------------

	/** The roles of a live entry the session may see (404 otherwise), with their actors, in billing order. */
	@Transactional(readOnly = true)
	public List<CastRole> list(SessionContext ctx, UUID entryId) {
		load(ctx, entryId);
		return roles.findForEntry(ctx, entryId);
	}

	/**
	 * Changes the character and / or the voice flag of a role (PATCH semantics). 404 for an entry the session can't see,
	 * a role of another entry, a nonexistent role and, in normal mode, a hidden actor's role.
	 */
	public CastRole update(SessionContext ctx, UUID entryId, UUID roleId, RoleChange change) {
		CastRole role = owned(ctx, entryId, roleId);
		if (change.characterPresent()) {
			role.setCharacterName(character(change.character(), "character"));
		}
		if (change.voice() != null) {
			role.setVoice(change.voice());
		}
		return role;
	}

	/** Removes a role (same 404s as {@link #update}); the actor stays. */
	public void remove(SessionContext ctx, UUID entryId, UUID roleId) {
		roles.remove(ctx, owned(ctx, entryId, roleId));
	}

	/**
	 * Adds a role by hand (decision D4), on any entry the session can see, with or without a TMDB id: an existing actor
	 * the session can see (by id; any other id is the 400 {@code person.id} of an unknown one) or a new actor by name
	 * (always created new: no matching by name, so normal mode can't learn a name only hidden entries use). The role has
	 * no billing order or episode count.
	 * <p>
	 * A pair the entry already has (the user's decision of 2026-11-22: the same actor with the same character ignoring
	 * case and extra spaces, {@link CharacterNames}) is not added again: the role the entry has is returned instead,
	 * unchanged, never an error. It is looked up among the roles the session may see, and that is every role of the
	 * actor on this entry: the entry is live and visible, and an actor the session can pick by id is visible to it, so
	 * a hidden actor's role (another person id) can never match and nothing hidden can be returned. A new actor by name
	 * is always a new person, so never a duplicate.
	 */
	public CastRole add(SessionContext ctx, UUID entryId, NewRole role) {
		Entry entry = load(ctx, entryId);
		String character = character(role.character(), "character");
		String name = role.personName() == null ? null : role.personName().strip();
		if ((role.personId() == null) == (name == null)) {
			throw new FieldValidationException("person", "needs either the id of an actor or a name");
		}
		Person person;
		if (role.personId() != null) {
			person = people.find(ctx, role.personId())
				.orElseThrow(() -> new FieldValidationException("person.id", "is not a known actor"));
			Optional<CastRole> existing = roles.findForEntry(ctx, entryId)
				.stream()
				.filter(r -> r.getPerson().getId().equals(role.personId())
						&& CharacterNames.same(r.getCharacterName(), character))
				.findFirst();
			if (existing.isPresent()) {
				return existing.get();
			}
		}
		else {
			if (name.isEmpty() || name.length() > MAX_NAME) {
				throw new FieldValidationException("person.name", "must be 1 to " + MAX_NAME + " characters");
			}
			person = people.save(new Person(null, name, null));
		}
		return roles.save(new CastRole(entry, person, character, role.voice(), null, null));
	}

	// -----------------------------------------------------------------------------------------------------------------
	// addCast and removeCast: the picks of the preview and the comparison screen, on create and update
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Resolves the picks against TMDB's credits of the title {@code tmdbId} (the cached details request in the
	 * session's mode) and checks them; writes nothing. A pick names a TMDB role by its actor's TMDB person id and TMDB's
	 * character, compared by {@link CharacterNames} (review R60). Errors go into {@code errors}, so the caller fails the
	 * whole create or update: picks without a TMDB id ({@code addCast}), a title TMDB doesn't know or, in normal mode,
	 * an adult one ({@code tmdbId}), an actor that is not in the title's cast ({@code addCast[i].tmdbPersonId}), a
	 * character that is no role of that actor ({@code addCast[i].tmdbCharacter}), a character that is too long
	 * ({@code addCast[i].character}). TMDB unreachable is the 503 ({@code TmdbUnavailableException}). Any role of the
	 * title is accepted, not only those of the first 20 actors. No picks: nothing to do (and no TMDB request). Runs
	 * inside the caller's create or update.
	 */
	public List<ResolvedRole> resolve(SessionContext ctx, EntryType type, Integer tmdbId, List<CastPick> picks,
			Map<String, String> errors) {
		if (picks == null || picks.isEmpty()) {
			return List.of();
		}
		if (tmdbId == null || type == null) {
			errors.put("addCast", "needs the entry's TMDB id");
			return List.of();
		}
		TmdbValues title;
		try {
			title = titles.fetchForEntry(ctx, type, tmdbId);
		}
		catch (FieldValidationException unknownToTmdb) {
			errors.putAll(unknownToTmdb.errors());
			return List.of();
		}
		List<ResolvedRole> resolved = new ArrayList<>();
		for (int i = 0; i < picks.size(); i++) {
			CastPick pick = picks.get(i);
			Optional<CastMember> member = pick.tmdbPersonId() == null ? Optional.empty()
					: title.castMember(pick.tmdbPersonId());
			if (member.isEmpty()) {
				errors.put("addCast[" + i + "].tmdbPersonId", "is not an actor of this title on TMDB");
				continue;
			}
			Optional<Role> role = member.get()
				.roles()
				.stream()
				.filter(r -> CharacterNames.same(r.character(), pick.tmdbCharacter()))
				.findFirst();
			if (role.isEmpty()) {
				errors.put("addCast[" + i + "].tmdbCharacter", "is not a role of this actor on TMDB");
				continue;
			}
			String character = trimmed(pick.character());
			if (character != null && character.length() > MAX_CHARACTER) {
				errors.put("addCast[" + i + "].character", "must be at most " + MAX_CHARACTER + " characters");
				continue;
			}
			resolved.add(new ResolvedRole(member.get(), role.get(), character, pick.voice()));
		}
		return resolved;
	}

	/**
	 * Attaches resolved picks to a saved entry: each actor is linked by TMDB person id, hidden or not, or created with
	 * TMDB's name, profile path and (decision D3) photo as the picture; an existing actor keeps its name, picture and profile path. A pick
	 * the entry already has a role for, i.e. a role of the same actor with the same character ignoring case and extra
	 * spaces ({@link CharacterNames}; checked against <i>every</i> role of the entry, also a hidden actor's), or that
	 * repeats in the picks, is skipped silently: never a duplicate, never an "already exists" (review R60). The role
	 * takes TMDB's billing order and (series) episode count, and the user's character and voice flag.
	 */
	public void attach(SessionContext ctx, Entry entry, List<ResolvedRole> resolved) {
		if (resolved.isEmpty()) {
			return;
		}
		Set<String> pairs = roles.rolePairsOf(ctx, entry.getId())
			.stream()
			.map(p -> CharacterNames.pair(p.personId(), p.character()))
			.collect(Collectors.toCollection(HashSet::new));
		for (ResolvedRole r : resolved) {
			CastMember member = r.member();
			Person person = people.findForLinking(ctx, member.tmdbPersonId())
				.orElseGet(() -> newActor(member));
			if (!pairs.add(CharacterNames.pair(person.getId(), r.character()))) {
				continue;
			}
			roles.save(new CastRole(entry, person, r.character(), r.voice(), member.order(),
					entry.getType() == EntryType.SERIES ? r.role().episodeCount() : null));
		}
	}

	/**
	 * A new actor from TMDB's cast: TMDB's name and profile path, and (decision D3) TMDB's photo as the picture, when
	 * the path is well-formed (the mapper gives none for a person TMDB flags {@code adult}). Only a new actor gets it.
	 */
	private Person newActor(CastMember member) {
		Person person = new Person(member.tmdbPersonId(), member.name(), member.profilePath());
		person.setPictureUrl(PictureUrls.tmdbProfileUrl(member.profilePath()));
		return people.save(person);
	}

	/**
	 * Removes the entry's roles with these ids ({@code removeCast}: the comparison screen's unticked attached roles,
	 * review R60). Only roles the session may see are reached ({@code findOwned}): in normal mode an id of a hidden
	 * actor's role, like one of another entry's role or of no role at all, changes nothing and is answered the same
	 * way as a role that is already gone. The actors stay.
	 */
	public void detach(SessionContext ctx, Entry entry, List<UUID> roleIds) {
		for (UUID id : new LinkedHashSet<>(roleIds)) {
			roles.findOwned(ctx, entry.getId(), id).ifPresent(role -> roles.remove(ctx, role));
		}
	}

	// -----------------------------------------------------------------------------------------------------------------
	// The TMDB cast of the preview and the comparison screen
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * The TMDB cast the session may be shown: in normal mode without the actors whose local actor (by TMDB person id)
	 * is hidden, left out <b>before</b> the first {@value #SHOWN_ACTORS} are taken, so the list keeps its length
	 * (residual risk 1). The cast comes sorted by billing order.
	 */
	@Transactional(readOnly = true)
	public List<CastMember> forSession(SessionContext ctx, List<CastMember> cast) {
		Set<Integer> hidden = people.tmdbPersonIdsHiddenFrom(ctx,
				cast.stream().map(CastMember::tmdbPersonId).collect(Collectors.toSet()));
		return cast.stream().filter(m -> !hidden.contains(m.tmdbPersonId())).limit(SHOWN_ACTORS).toList();
	}

	/**
	 * The comparison screen's cast: every TMDB role with the ids of the entry's roles <i>the session may see</i> that
	 * are that role (same actor by TMDB person id, same character ignoring case and extra spaces; review R60), so
	 * normal mode never sees a hidden actor's role as attached. A role whose character was changed on the entry page
	 * is not recognised (accepted by the user).
	 */
	@Transactional(readOnly = true)
	public List<CastMember> withAttached(SessionContext ctx, UUID entryId, List<CastMember> cast) {
		Map<String, List<UUID>> byPair = new HashMap<>();
		for (CastRole role : roles.findForEntry(ctx, entryId)) {
			Integer tmdbPersonId = role.getPerson().getTmdbPersonId();
			if (tmdbPersonId != null) {
				byPair.computeIfAbsent(CharacterNames.tmdbPair(tmdbPersonId, role.getCharacterName()),
						k -> new ArrayList<>())
					.add(role.getId());
			}
		}
		return cast.stream()
			.map(m -> m.withRoles(m.roles()
				.stream()
				.map(r -> r.withAttached(
						byPair.getOrDefault(CharacterNames.tmdbPair(m.tmdbPersonId(), r.character()), List.of())))
				.toList()))
			.toList();
	}

	// -----------------------------------------------------------------------------------------------------------------

	private Entry load(SessionContext ctx, UUID entryId) {
		return entries.findLive(ctx, entryId).orElseThrow(NotFoundException::new);
	}

	private CastRole owned(SessionContext ctx, UUID entryId, UUID roleId) {
		load(ctx, entryId);
		return roles.findOwned(ctx, entryId, roleId).orElseThrow(NotFoundException::new);
	}

	/** A character text: trimmed, blank = none, at most {@value #MAX_CHARACTER} characters (400 under {@code key}). */
	private static String character(String raw, String key) {
		String character = trimmed(raw);
		if (character != null && character.length() > MAX_CHARACTER) {
			throw new FieldValidationException(key, "must be at most " + MAX_CHARACTER + " characters");
		}
		return character;
	}

	private static String trimmed(String raw) {
		return raw == null || raw.isBlank() ? null : raw.strip();
	}

}
