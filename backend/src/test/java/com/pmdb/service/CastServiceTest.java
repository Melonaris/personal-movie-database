package com.pmdb.service;

import static com.pmdb.service.Inputs.input;
import static com.pmdb.service.Inputs.movie;
import static com.pmdb.service.Inputs.series;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.CastPick;
import com.pmdb.model.NewRole;
import com.pmdb.model.RoleChange;
import com.pmdb.model.SessionContext;
import com.pmdb.model.TmdbDiff;
import com.pmdb.model.TmdbValues;
import com.pmdb.model.TmdbValues.CastMember;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.Person;
import com.pmdb.repository.PersonRepository;
import com.pmdb.model.enums.EntryType;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The cast rules of the service layer (plan.md → Feature 5, step 13) against a real database and the WireMock TMDB:
 * {@code addCast} on create and update, the duplicate skip and the linking, role edits, the trash, adding by hand, the
 * TMDB cast of the preview and the diff, pictures and the hidden flag. Every test rolls back.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@Transactional
class CastServiceTest {

	static final SessionContext NORMAL = SessionContext.NORMAL;

	static final SessionContext FULL = SessionContext.FULL;

	/**
	 * Dr. Strangelove (935): Peter Sellers' "Group Capt. Lionel Mandrake / President Merkin Muffley / Dr. Strangelove",
	 * TMDB's characters, which identify his roles with his TMDB person id (review R60).
	 */
	static final String MANDRAKE = "Group Capt. Lionel Mandrake";

	static final String MUFFLEY = "President Merkin Muffley";

	static final String STRANGELOVE = "Dr. Strangelove";

	static final int SELLERS = 12446;

	/** A pick of one of Peter Sellers' TMDB roles, with the user's character and voice flag. */
	static CastPick sellers(String tmdbCharacter, String character, boolean voice) {
		return new CastPick(SELLERS, tmdbCharacter, character, voice);
	}

	@Autowired
	EntryService entries;

	@Autowired
	CastService cast;

	@Autowired
	PersonService people;

	@Autowired
	PersonRepository personRepository;

	@Autowired
	TrashService trash;

	@Autowired
	TmdbService tmdb;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	EntityManager em;

	/** The actor as the session sees it; 404 like the person page when it can't. */
	private Person actor(SessionContext ctx, UUID id) {
		return personRepository.find(ctx, id).orElseThrow(NotFoundException::new);
	}

	private UUID strangelove(SessionContext ctx, CastPick... picks) {
		return entries.create(ctx, movie("Dr. Strangelove").set("tmdbId", 935).addCast(picks).build()).entry().getId();
	}

	/** Rows in the table, after writing what JPA still holds. */
	private int count(String table) {
		em.flush();
		return jdbc.queryForObject("select count(*) from " + table, Integer.class);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// addCast
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void picksAreAttachedWithTmdbsActorAndOrderAndTheUsersCharacterAndVoice() {
		UUID id = strangelove(NORMAL, sellers(MANDRAKE, "  Group Capt. Lionel Mandrake ", false),
				sellers(STRANGELOVE, "Strangelove himself", true));

		List<CastRole> roles = cast.list(NORMAL, id);
		assertThat(roles).extracting(CastRole::getCharacterName)
			.containsExactlyInAnyOrder("Group Capt. Lionel Mandrake", "Strangelove himself");
		CastRole voice = roles.stream().filter(CastRole::isVoice).findFirst().orElseThrow();
		assertThat(voice.getCharacterName()).isEqualTo("Strangelove himself");
		assertThat(roles).allSatisfy(r -> {
			assertThat(r.getBillingOrder()).isZero();
			assertThat(r.getEpisodeCount()).isNull();
			assertThat(r.getPerson().getTmdbPersonId()).isEqualTo(SELLERS);
			assertThat(r.getPerson().getName()).isEqualTo("Peter Sellers");
			assertThat(r.getPerson().getTmdbProfilePath()).startsWith("/");
			assertThat(r.getPerson().getPictureUrl()).as("a new actor gets TMDB's photo (D3)")
				.isEqualTo("https://image.tmdb.org/t/p/w185" + r.getPerson().getTmdbProfilePath());
		});
		assertThat(count("person")).as("one actor for both roles").isEqualTo(1);
	}

	@Test
	void addCastOnAnUpdateResolvesAgainstTheNewTmdbId() {
		// Heat (949) is stored, but the update moves the entry to Dr. Strangelove (935): its role is the one resolved
		UUID id = entries.create(NORMAL, movie("Heat").set("tmdbId", 949).build()).entry().getId();
		entries.update(NORMAL, id, input().set("tmdbId", 935).addCast(sellers(MANDRAKE, "Mandrake", false)).build());
		assertThat(cast.list(NORMAL, id)).extracting(CastRole::getCharacterName).containsExactly("Mandrake");

		// without a TMDB id after the update there is nothing to resolve against
		assertThatThrownBy(() -> entries.update(NORMAL, id,
				input().set("tmdbId", null).addCast(sellers(MUFFLEY, null, false)).build()))
			.isInstanceOfSatisfying(FieldValidationException.class,
					e -> assertThat(e.errors()).containsEntry("addCast", "needs the entry's TMDB id"));
		assertThat(cast.list(NORMAL, id)).extracting(CastRole::getCharacterName).containsExactly("Mandrake");
	}

	@Test
	void nothingIsAttachedThatWasNotSent() {
		UUID id = strangelove(NORMAL);
		assertThat(cast.list(NORMAL, id)).isEmpty();
		assertThat(count("person")).isZero();
		entries.update(NORMAL, id, input().set("title", "Dr. Strangelove 2").build());
		assertThat(count("entry_cast")).isZero();
	}

	@Test
	void anyErrorFailsTheWholeCreateAndWritesNothing() {
		assertThatThrownBy(() -> strangelove(NORMAL, sellers(MANDRAKE, null, false),
				sellers("Not his character", null, false), sellers(MUFFLEY, "x".repeat(201), false),
				new CastPick(null, MANDRAKE, null, false)))
			.isInstanceOfSatisfying(FieldValidationException.class,
					e -> assertThat(e.errors()).containsOnlyKeys("addCast[1].tmdbCharacter", "addCast[2].character",
							"addCast[3].tmdbPersonId"));
		// an actor of another title (Heat's Al Pacino) is not an actor of this one
		assertThatThrownBy(() -> strangelove(NORMAL, new CastPick(1158, "Lt. Vincent Hanna", null, false)))
			.isInstanceOfSatisfying(FieldValidationException.class,
					e -> assertThat(e.errors()).containsOnlyKeys("addCast[0].tmdbPersonId"));

		assertThatThrownBy(() -> entries.create(NORMAL,
				movie("No TMDB").addCast(sellers(MANDRAKE, null, false)).build()))
			.isInstanceOfSatisfying(FieldValidationException.class,
					e -> assertThat(e.errors()).containsEntry("addCast", "needs the entry's TMDB id"));
		assertThatThrownBy(() -> entries.create(NORMAL,
				movie("Unknown").set("tmdbId", 1).addCast(sellers(MANDRAKE, null, false)).build()))
			.isInstanceOfSatisfying(FieldValidationException.class,
					e -> assertThat(e.errors()).containsEntry("tmdbId", "TMDB has no MOVIE with this id"));
		// in normal mode an adult title answers like one TMDB doesn't know
		assertThatThrownBy(() -> entries.create(NORMAL,
				movie("Adult").set("tmdbId", 990100).addCast(sellers(MANDRAKE, null, false)).build()))
			.isInstanceOfSatisfying(FieldValidationException.class,
					e -> assertThat(e.errors()).containsEntry("tmdbId", "TMDB has no MOVIE with this id"));
		assertThat(count("entry")).isZero();
		assertThat(count("person")).isZero();
		assertThat(count("entry_cast")).isZero();

		UUID id = strangelove(NORMAL);
		assertThatThrownBy(() -> entries.update(NORMAL, id, input().set("title", "Changed")
			.addCast(sellers(MANDRAKE, null, false), new CastPick(1, "nope", null, false))
			.build())).isInstanceOf(FieldValidationException.class);
		assertThat(entries.get(NORMAL, id).entry().getTitle()).isEqualTo("Dr. Strangelove");
		assertThat(count("entry_cast")).isZero();

		// TMDB's character is compared ignoring case and extra spaces
		assertThat(cast.list(NORMAL, strangelove(NORMAL, sellers("  dr.  STRANGELOVE ", null, false)))).hasSize(1);
	}

	/**
	 * Review R60: a pick of a pair the entry has (a role of the same actor with the same character, ignoring case and
	 * extra spaces; no character is a character of its own) or that repeats in the request is skipped silently.
	 */
	@Test
	void aPairTheEntryHasOrThatRepeatsCountsOnce() {
		UUID id = strangelove(NORMAL, sellers(MANDRAKE, "Mandrake", false), sellers(MANDRAKE, " MANDRAKE ", true),
				sellers(MUFFLEY, "mandrake", false));
		entries.update(NORMAL, id, input().addCast(sellers(MANDRAKE, "mAnDrAkE", true), sellers(MUFFLEY, null, false),
				sellers(STRANGELOVE, " ", false), sellers(STRANGELOVE, "Dr.  Strangelove", false)).build());
		assertThat(cast.list(NORMAL, id)).extracting(CastRole::getCharacterName)
			.containsExactlyInAnyOrder("Mandrake", null, "Dr.  Strangelove");
		assertThat(count("entry_cast")).isEqualTo(3);
		// a role added by hand counts too
		cast.add(NORMAL, id, new NewRole(cast.list(NORMAL, id).getFirst().getPerson().getId(), null, "Narrator", false));
		entries.update(NORMAL, id, input().addCast(sellers(MUFFLEY, "narrator", false)).build());
		assertThat(count("entry_cast")).isEqualTo(4);
	}

	/**
	 * Review R60: {@code removeCast} removes the entry's roles the session may see, before {@code addCast}, so one save
	 * can untick a role and tick another; in normal mode a hidden actor's role, another entry's role and an unknown id
	 * change nothing.
	 */
	@Test
	void removeCastRemovesOnlyRolesTheSessionMaySee() {
		UUID id = strangelove(FULL, sellers(MANDRAKE, "Mandrake", false), sellers(MUFFLEY, "Muffley", false));
		UUID other = strangelove(NORMAL, sellers(STRANGELOVE, null, false));
		List<CastRole> roles = cast.list(FULL, id);
		UUID mandrake = roles.stream().filter(r -> "Mandrake".equals(r.getCharacterName())).findFirst().orElseThrow()
			.getId();
		UUID muffley = roles.stream().filter(r -> "Muffley".equals(r.getCharacterName())).findFirst().orElseThrow()
			.getId();
		UUID otherRole = cast.list(NORMAL, other).getFirst().getId();

		// another entry's role and an unknown id: nothing
		entries.update(NORMAL, id, input().removeCast(otherRole, UUID.randomUUID()).build());
		assertThat(count("entry_cast")).isEqualTo(3);
		// untick Muffley and tick it again in the same save: removed first, then added anew
		entries.update(NORMAL, id, input().removeCast(muffley, mandrake, mandrake)
			.addCast(sellers(MUFFLEY, "Muffley", true))
			.build());
		assertThat(cast.list(NORMAL, id)).extracting(CastRole::getCharacterName, CastRole::isVoice)
			.containsExactly(tuple("Muffley", true));
		assertThat(cast.list(NORMAL, id).getFirst().getId()).isNotEqualTo(muffley);
		assertThat(count("person")).as("the actor stays").isEqualTo(1);

		// a hidden actor's role: untouched by normal mode, removed by full mode
		UUID kept = cast.list(NORMAL, id).getFirst().getId();
		people.setHidden(FULL, cast.list(FULL, id).getFirst().getPerson().getId(), true);
		entries.update(NORMAL, id, input().removeCast(kept).build());
		assertThat(cast.list(FULL, id)).hasSize(1);
		entries.update(FULL, id, input().removeCast(kept).build());
		assertThat(cast.list(FULL, id)).isEmpty();
		assertThat(count("entry_cast")).isEqualTo(1);
	}

	/** Residual risk 4: normal mode links a hidden actor's row (never a visible duplicate) and never shows the role. */
	@Test
	void normalModeLinksAHiddenActorSilentlyAndNeverShowsItsRole() {
		UUID first = strangelove(FULL, sellers(MANDRAKE, null, false));
		Person sellers = cast.list(FULL, first).getFirst().getPerson();
		people.setHidden(FULL, sellers.getId(), true);

		UUID second = strangelove(NORMAL, sellers(MUFFLEY, "Muffley", false));
		assertThat(cast.list(NORMAL, second)).isEmpty();
		assertThat(cast.list(FULL, second)).singleElement()
			.satisfies(r -> assertThat(r.getPerson().getId()).isEqualTo(sellers.getId()));
		assertThat(count("person")).isEqualTo(1);
		// the hidden actor's pair on the entry is skipped like any attached pair, also in normal mode (no error)
		entries.update(NORMAL, second, input().addCast(sellers(MUFFLEY, " MUFFLEY ", false)).build());
		assertThat(count("entry_cast")).isEqualTo(2);
	}

	@Test
	void anExistingActorKeepsItsNameAndPicture() {
		UUID first = strangelove(NORMAL, sellers(MANDRAKE, null, false));
		UUID person = cast.list(NORMAL, first).getFirst().getPerson().getId();
		people.setPicture(NORMAL, person, "https://example.org/sellers.jpg");
		em.flush();
		jdbc.update("update person set name = 'P. Sellers' where id = ?", person);
		em.clear();

		UUID second = strangelove(NORMAL, sellers(MUFFLEY, null, false));
		Person linked = cast.list(NORMAL, second).getFirst().getPerson();
		assertThat(linked.getId()).isEqualTo(person);
		assertThat(linked.getName()).isEqualTo("P. Sellers");
		assertThat(linked.getPictureUrl()).isEqualTo("https://example.org/sellers.jpg");
	}

	@Test
	void seriesRolesGetTheirEpisodeCount() {
		UUID id = entries.create(NORMAL, series("Over the Garden Wall").set("tmdbId", 61617)
			.addCast(new CastPick(109, "Wirt", "Wirt", true), new CastPick(8930, "Quincy Endicott", "Quincy", true),
					new CastPick(8930, "Adelaide", null, true))
			.build()).entry().getId();
		assertThat(cast.list(NORMAL, id)).extracting(CastRole::getEpisodeCount).containsExactly(10, 1, 1);
		assertThat(cast.list(NORMAL, id)).extracting(r -> r.getPerson().getName(), CastRole::getCharacterName)
			.containsExactlyInAnyOrder(tuple("Elijah Wood", "Wirt"), tuple("John Cleese", null), tuple("John Cleese", "Quincy"));
	}

	/** Decision D3: the profile path of a cast member TMDB flags adult is stored too, and becomes the default picture. */
	@Test
	void anAdultFlaggedCastMemberGetsItsProfilePathAndPicture() {
		UUID id = entries.create(FULL, series("Breaking Bad").set("tmdbId", 1396)
			.addCast(new CastPick(1063149, "Public Defender", null, false),
					new CastPick(17419, "Walter White", null, false))
			.build()).entry().getId();
		assertThat(cast.list(FULL, id)).extracting(r -> r.getPerson().getName(), r -> r.getPerson().getTmdbProfilePath())
			.containsExactly(tuple("Bryan Cranston", "/7Jahy5LZX2Fo8fGJltMreAI49hC.jpg"),
					tuple("Eric Price", "/ubz1x3b3osigzaaitLuGnofDE.jpg"));
		assertThat(cast.list(FULL, id)).extracting(r -> r.getPerson().getName(), r -> r.getPerson().getPictureUrl())
			.containsExactly(tuple("Bryan Cranston", "https://image.tmdb.org/t/p/w185/7Jahy5LZX2Fo8fGJltMreAI49hC.jpg"),
					tuple("Eric Price", "https://image.tmdb.org/t/p/w185/ubz1x3b3osigzaaitLuGnofDE.jpg"));
	}

	/** Decision D3: only a new actor gets TMDB's photo; an existing one that has none (the user's choice) stays so. */
	@Test
	void anExistingActorWithoutPictureDoesNotGetTmdbsPhoto() {
		UUID first = strangelove(NORMAL, sellers(MANDRAKE, null, false));
		UUID person = cast.list(NORMAL, first).getFirst().getPerson().getId();
		jdbc.update("update person set picture_url = null where id = ?", person);
		em.clear();

		UUID second = strangelove(NORMAL, sellers(MUFFLEY, null, false));
		Person linked = cast.list(NORMAL, second).getFirst().getPerson();
		assertThat(linked.getId()).isEqualTo(person);
		assertThat(linked.getPictureUrl()).isNull();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Edit, remove, trash
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void aRoleIsEditedWithPatchSemanticsAndRemovedWithoutItsActor() {
		UUID id = strangelove(NORMAL, sellers(MANDRAKE, "Mandrake", false));
		UUID role = cast.list(NORMAL, id).getFirst().getId();

		assertThat(cast.update(NORMAL, id, role, new RoleChange(false, null, true)).getCharacterName())
			.isEqualTo("Mandrake");
		CastRole changed = cast.update(NORMAL, id, role, new RoleChange(true, "  Lionel  ", null));
		assertThat(changed.getCharacterName()).isEqualTo("Lionel");
		assertThat(changed.isVoice()).isTrue();
		assertThat(cast.update(NORMAL, id, role, new RoleChange(true, " ", false)).getCharacterName()).isNull();
		assertThatThrownBy(() -> cast.update(NORMAL, id, role, new RoleChange(true, "x".repeat(201), null)))
			.isInstanceOfSatisfying(FieldValidationException.class,
					e -> assertThat(e.errors()).containsOnlyKeys("character"));

		UUID other = strangelove(NORMAL);
		assertThatThrownBy(() -> cast.update(NORMAL, other, role, new RoleChange(false, null, true)))
			.isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> cast.remove(NORMAL, id, UUID.randomUUID())).isInstanceOf(NotFoundException.class);

		cast.remove(NORMAL, id, role);
		assertThat(cast.list(NORMAL, id)).isEmpty();
		assertThat(count("person")).isEqualTo(1);
	}

	@Test
	void normalModeNeverReachesAHiddenActorsRoleOrAHiddenEntrysRoles() {
		UUID id = strangelove(FULL, sellers(MANDRAKE, "Mandrake", false), sellers(MUFFLEY, "Muffley", false));
		List<CastRole> roles = cast.list(FULL, id);
		people.setHidden(FULL, roles.getFirst().getPerson().getId(), true);
		UUID role = roles.getFirst().getId();
		assertThat(cast.list(NORMAL, id)).isEmpty();
		assertThatThrownBy(() -> cast.update(NORMAL, id, role, new RoleChange(true, "x", null)))
			.isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> cast.remove(NORMAL, id, role)).isInstanceOf(NotFoundException.class);
		assertThat(count("entry_cast")).isEqualTo(2);

		UUID hidden = entries.create(FULL, movie("Secret").set("tmdbId", 935).hidden(true)
			.addCast(sellers(STRANGELOVE, null, false)).build()).entry().getId();
		assertThatThrownBy(() -> cast.list(NORMAL, hidden)).isInstanceOf(NotFoundException.class);
	}

	@Test
	void rolesSurviveTheTrashAndGoWithThePermanentDeleteWhileTheActorStays() {
		UUID id = strangelove(NORMAL, sellers(MANDRAKE, "Mandrake", false), sellers(MUFFLEY, "Muffley", false));
		trash.moveToTrash(NORMAL, id);
		assertThatThrownBy(() -> cast.list(NORMAL, id)).isInstanceOf(NotFoundException.class);
		assertThat(count("entry_cast")).isEqualTo(2);
		trash.restore(NORMAL, id);
		assertThat(cast.list(NORMAL, id)).hasSize(2);

		trash.moveToTrash(NORMAL, id);
		trash.deletePermanently(NORMAL, id);
		assertThat(count("entry_cast")).isZero();
		assertThat(count("person")).isEqualTo(1);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Adding by hand (decision D4)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void anActorIsAddedByHandAsAnExistingVisibleOneOrANewOne() {
		UUID withTmdb = strangelove(NORMAL, sellers(MANDRAKE, null, false));
		UUID sellers = cast.list(NORMAL, withTmdb).getFirst().getPerson().getId();
		UUID plain = entries.create(NORMAL, movie("Home video").build()).entry().getId();

		CastRole existing = cast.add(NORMAL, plain, new NewRole(sellers, null, " Uncle ", true));
		assertThat(existing.getPerson().getId()).isEqualTo(sellers);
		assertThat(existing.getCharacterName()).isEqualTo("Uncle");
		assertThat(existing.isVoice()).isTrue();
		assertThat(existing.getBillingOrder()).isNull();

		CastRole created = cast.add(NORMAL, plain, new NewRole(null, "  Aunt Mary ", null, false));
		assertThat(created.getPerson().getName()).isEqualTo("Aunt Mary");
		assertThat(created.getPerson().getTmdbPersonId()).isNull();
		// names are never matched: the same name is a second actor
		cast.add(NORMAL, plain, new NewRole(null, "Aunt Mary", null, false));
		assertThat(count("person")).isEqualTo(3);
		assertThat(cast.list(NORMAL, plain)).hasSize(3);
	}

	@Test
	void addingByHandRefusesActorsTheSessionCannotSeeAndBadInput() {
		UUID plain = entries.create(NORMAL, movie("Home video").build()).entry().getId();
		UUID onlyHidden = cast.add(FULL, entries.create(FULL, movie("Secret").hidden(true).build()).entry().getId(),
				new NewRole(null, "Only on a hidden entry", null, false)).getPerson().getId();
		for (UUID none : List.of(onlyHidden, UUID.randomUUID())) {
			assertThatThrownBy(() -> cast.add(NORMAL, plain, new NewRole(none, null, null, false)))
				.isInstanceOfSatisfying(FieldValidationException.class,
						e -> assertThat(e.errors()).containsEntry("person.id", "is not a known actor"));
		}
		assertThatThrownBy(() -> cast.add(NORMAL, plain, new NewRole(onlyHidden, "Both", null, false)))
			.isInstanceOfSatisfying(FieldValidationException.class, e -> assertThat(e.errors()).containsOnlyKeys("person"));
		assertThatThrownBy(() -> cast.add(NORMAL, plain, new NewRole(null, null, null, false)))
			.isInstanceOfSatisfying(FieldValidationException.class, e -> assertThat(e.errors()).containsOnlyKeys("person"));
		assertThatThrownBy(() -> cast.add(NORMAL, plain, new NewRole(null, "  ", null, false)))
			.isInstanceOfSatisfying(FieldValidationException.class,
					e -> assertThat(e.errors()).containsOnlyKeys("person.name"));
		assertThatThrownBy(() -> cast.add(NORMAL, UUID.randomUUID(), new NewRole(null, "x", null, false)))
			.isInstanceOf(NotFoundException.class);
		// full mode sees it
		assertThat(cast.add(FULL, plain, new NewRole(onlyHidden, null, null, false)).getPerson().getId())
			.isEqualTo(onlyHidden);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// The TMDB cast of the preview and the comparison screen
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void thePreviewOffersTheFirst20ActorsWithoutHiddenOnesInNormalMode() {
		TmdbValues heat = tmdb.preview(NORMAL, EntryType.MOVIE, 949);
		assertThat(heat.cast()).hasSize(20);
		assertThat(heat.cast().getFirst().name()).isEqualTo("Al Pacino");
		// Al Pacino's actor is hidden: normal mode doesn't see him, and the 21st actor moves up
		jdbc.update("insert into person (id, tmdb_person_id, name, hidden) values (?, 1158, 'Al Pacino', true)",
				UUID.randomUUID());
		TmdbValues normal = tmdb.preview(NORMAL, EntryType.MOVIE, 949);
		assertThat(normal.cast()).hasSize(20).extracting(CastMember::name).doesNotContain("Al Pacino");
		assertThat(normal.cast().getFirst().name()).isEqualTo("Robert De Niro");
		assertThat(normal.cast().getLast().name()).isEqualTo("Henry Rollins");
		assertThat(tmdb.preview(FULL, EntryType.MOVIE, 949).cast().getFirst().name()).isEqualTo("Al Pacino");
		// a title with fewer actors offers them all
		assertThat(tmdb.preview(NORMAL, EntryType.MOVIE, 935).cast()).hasSize(20);
		assertThat(tmdb.preview(NORMAL, EntryType.SERIES, 61617).cast()).hasSize(20);
	}

	/** The ids of the attached roles of each TMDB role, per Peter Sellers' role in the cast (none if he isn't in it). */
	private static List<List<UUID>> sellersAttached(TmdbDiff diff) {
		return diff.cast()
			.stream()
			.filter(m -> m.tmdbPersonId() == SELLERS)
			.flatMap(m -> m.roles().stream())
			.map(TmdbValues.Role::attachedRoleIds)
			.toList();
	}

	/**
	 * Review R60: a TMDB role is attached when the entry has a role of the same actor (by TMDB person id) with the same
	 * character, ignoring case and extra spaces, also one added by hand; only roles the session may see count.
	 */
	@Test
	void theDiffMarksTheRolesTheEntryHasThatTheSessionMaySee() {
		UUID id = strangelove(FULL, sellers(MANDRAKE, " group capt.  lionel MANDRAKE", false),
				sellers(MUFFLEY, "Muffley", false));
		UUID mandrake = cast.list(FULL, id).stream().filter(r -> !"Muffley".equals(r.getCharacterName())).findFirst()
			.orElseThrow()
			.getId();
		UUID sellersId = cast.list(FULL, id).getFirst().getPerson().getId();
		UUID byHand = cast.add(FULL, id, new NewRole(sellersId, null, "DR. STRANGELOVE", false)).getId();
		cast.add(FULL, id, new NewRole(null, "Hand-made", null, false));
		TmdbDiff diff = tmdb.diff(NORMAL, id);
		assertThat(sellersAttached(diff)).as("Muffley was renamed: not recognised")
			.containsExactly(List.of(mandrake), List.of(), List.of(byHand));
		assertThat(diff.cast()).hasSize(20);
		assertThat(diff.cast().stream().filter(m -> m.tmdbPersonId() != SELLERS).flatMap(m -> m.roles().stream()))
			.allSatisfy(r -> assertThat(r.attachedRoleIds()).isEmpty());
		assertThat(tmdb.preview(NORMAL, EntryType.MOVIE, 935).cast().getFirst().roles())
			.as("the preview has no entry")
			.allSatisfy(r -> assertThat(r.attachedRoleIds()).isEmpty());
		assertThat(diff.differing()).doesNotContain("cast");
		assertThat(diff.tmdb().cast()).as("the diff sides carry no cast").isEmpty();
		people.setHidden(FULL, cast.list(FULL, id).stream()
			.filter(r -> Integer.valueOf(SELLERS).equals(r.getPerson().getTmdbPersonId()))
			.findFirst()
			.orElseThrow()
			.getPerson()
			.getId(), true);
		TmdbDiff normal = tmdb.diff(NORMAL, id);
		assertThat(normal.cast()).extracting(CastMember::name).doesNotContain("Peter Sellers").hasSize(20);
		assertThat(normal.cast().stream().flatMap(m -> m.roles().stream()))
			.allSatisfy(r -> assertThat(r.attachedRoleIds()).isEmpty());
		assertThat(sellersAttached(tmdb.diff(FULL, id))).containsExactly(List.of(mandrake), List.of(),
				List.of(byHand));
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Pictures and the hidden flag
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void picturesFollowTheUrlRule() {
		UUID id = strangelove(NORMAL, sellers(MANDRAKE, null, false));
		UUID person = cast.list(NORMAL, id).getFirst().getPerson().getId();
		assertThat(people.setPicture(NORMAL, person, " HTTPS://example.org/a.jpg ").getPictureUrl())
			.isEqualTo("HTTPS://example.org/a.jpg");
		for (String bad : List.of("javascript:alert(1)", "ftp://example.org/a.jpg", "https://user:pw@example.org/a.jpg",
				"https://example.org/a b.jpg", "/relative.jpg", "https://", "", "https://example.org/" + "a".repeat(1981))) {
			assertThatThrownBy(() -> people.setPicture(NORMAL, person, bad)).as(bad)
				.isInstanceOfSatisfying(FieldValidationException.class, e -> assertThat(e.errors())
					.containsExactly(java.util.Map.entry("pictureUrl", PictureUrls.MESSAGE)));
		}
		assertThat(actor(NORMAL, person).getPictureUrl()).isEqualTo("HTTPS://example.org/a.jpg");
		people.removePicture(NORMAL, person);
		assertThat(actor(NORMAL, person).getPictureUrl()).isNull();
		assertThatThrownBy(() -> people.setPicture(NORMAL, UUID.randomUUID(), "https://example.org/a.jpg"))
			.isInstanceOf(NotFoundException.class);
	}

	@Test
	void onlyFullModeHidesAnActorAndAHiddenActorDoesNotExistInNormalMode() {
		UUID id = strangelove(NORMAL, sellers(MANDRAKE, null, false));
		UUID person = cast.list(NORMAL, id).getFirst().getPerson().getId();
		assertThatThrownBy(() -> people.setHidden(NORMAL, person, true)).isInstanceOf(NotFoundException.class);
		assertThat(actor(NORMAL, person).isHidden()).isFalse();
		assertThat(people.setHidden(FULL, person, true).isHidden()).isTrue();
		assertThatThrownBy(() -> actor(NORMAL, person)).isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> people.setPicture(NORMAL, person, "https://example.org/a.jpg"))
			.isInstanceOf(NotFoundException.class);
		assertThat(people.setHidden(FULL, person, null).isHidden()).as("null changes nothing").isTrue();
		// hiding an actor never hides the entry
		assertThat(entries.get(NORMAL, id).entry().isHidden()).isFalse();
	}

}
