package com.pmdb.controller.mapper;

import com.pmdb.controller.dto.cast.CastRoleResponse;
import com.pmdb.controller.dto.cast.CastRoleUpdateRequest;
import com.pmdb.controller.dto.cast.FullPersonResponse;
import com.pmdb.controller.dto.cast.PersonEntriesResponse;
import com.pmdb.controller.dto.entry.EntryView;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.PersonEntries;
import java.util.function.Function;
import com.pmdb.controller.dto.cast.PersonResponse;
import com.pmdb.controller.dto.cast.PersonUpdateRequest;
import com.pmdb.controller.dto.cast.PersonView;
import com.pmdb.controller.dto.cast.NewRoleRequest;
import com.pmdb.model.NewRole;
import com.pmdb.model.RoleChange;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.Person;
import java.util.List;
import org.mapstruct.Mapper;

/**
 * Actors and roles → response DTOs, and the role and actor requests → service inputs (step 13). The actor's shape is
 * chosen by mode: {@link FullPersonResponse} (with {@code hidden}) for full sessions, {@link PersonResponse} (no such
 * property) for normal ones; a role carries its actor in that shape. The roles come with their actor loaded (the
 * repository fetches it).
 */
@Mapper
public interface CastMapper {

	default PersonView toView(SessionContext ctx, Person person) {
		return ctx.fullAccess() ? toFull(person) : toNormal(person);
	}

	default List<PersonView> toViews(SessionContext ctx, List<Person> people) {
		return people.stream().map(p -> toView(ctx, p)).toList();
	}

	PersonResponse toNormal(Person person);

	FullPersonResponse toFull(Person person);

	default CastRoleResponse toRole(SessionContext ctx, CastRole role) {
		return new CastRoleResponse(role.getId(), toView(ctx, role.getPerson()), role.getCharacterName(), role.isVoice(),
				role.getBillingOrder(), role.getEpisodeCount());
	}

	default List<CastRoleResponse> toRoles(SessionContext ctx, List<CastRole> roles) {
		return roles.stream().map(r -> toRole(ctx, r)).toList();
	}

	/** The person page (decision D1); {@code entryView} maps an entry to the session's shape ({@code EntryMapper}). */
	default PersonEntriesResponse toPersonEntries(SessionContext ctx, PersonEntries page,
			Function<EntryWithStates, EntryView> entryView) {
		return new PersonEntriesResponse(toView(ctx, page.person()), page.entries()
			.stream()
			.map(e -> new PersonEntriesResponse.Item(entryView.apply(e.entry()), e.roles()
				.stream()
				.map(r -> new PersonEntriesResponse.Role(r.getId(), r.getCharacterName(), r.isVoice(), r.getBillingOrder(),
						r.getEpisodeCount()))
				.toList()))
			.toList());
	}

	/** A role added by hand (decision D4); an absent {@code voice} is false. */
	default NewRole toNewRole(NewRoleRequest request) {
		return new NewRole(request.person().id(), request.person().name(), request.character(),
				Boolean.TRUE.equals(request.voice()));
	}

	/** A role edit with PATCH semantics (an absent body changes nothing). */
	default RoleChange toChange(CastRoleUpdateRequest request) {
		return request == null ? new RoleChange(false, null, null)
				: new RoleChange(request.isCharacterPresent(), request.getCharacter(), request.getVoice());
	}

	/**
	 * The {@code hidden} value of an actor update, for the service: only a full session's value is read at all (the
	 * endpoint is full-only anyway); a normal session's is dropped whatever it is, like any unknown property.
	 */
	default Boolean hiddenOf(SessionContext ctx, PersonUpdateRequest request) {
		return ctx.fullAccess() && request != null ? HiddenFlag.parse(request.hidden()) : null;
	}

}
