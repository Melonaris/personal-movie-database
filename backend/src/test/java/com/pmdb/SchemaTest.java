package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.model.field.FieldMetadata;
import com.pmdb.service.FieldMetadataService;
import java.sql.Connection;
import java.sql.Savepoint;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** V1__init.sql: extension, base field rows, constraints and cascades. Every test rolls back. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class SchemaTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	FieldMetadataService fields;

	@Test
	void pgTrgmIsInstalled() {
		assertThat(jdbc.queryForObject("select count(*) from pg_extension where extname = 'pg_trgm'", Integer.class))
				.isEqualTo(1);
	}

	@Test
	void fieldDefinitionIsDroppedAndNeedsInputComesFromTheAnnotations() {
		// V12 dropped the table and the foreign key that pointed at it; the code now checks marker keys
		// (FieldStateServiceTest: marking an unknown key is a validation error)
		assertThat(jdbc.queryForObject("select count(*) from information_schema.tables"
				+ " where table_name = 'field_definition'", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from information_schema.table_constraints"
				+ " where constraint_name = 'entry_unknown_field_field_key_fkey'", Integer.class)).isZero();
		// the base fields: the ones that need input are annotated needsInput = true in Entry
		assertThat(fields.fields(true).stream().filter(FieldMetadata::needsInput).map(FieldMetadata::key).toList())
			.containsExactlyInAnyOrder("type", "status", "title", "originalTitle", "releaseDate", "description",
					"runtimeMinutes", "seriesStatus");
		assertThat(fields.find("posterPath", false).orElseThrow().needsInput()).isFalse();
		assertThat(fields.find("tmdbId", false).orElseThrow().needsInput()).isFalse();
		assertThat(fields.find("hidden", true).orElseThrow().needsInput()).isFalse();
	}

	@Test
	void theOldLoginsSessionTableIsDropped() {
		// V18: the login is the single sign-on's
		assertThat(jdbc.queryForObject("select count(*) from information_schema.tables"
				+ " where table_name = 'auth_session'", Integer.class)).isZero();
	}

	@Test
	void deletingAnEntryCascadesToEverythingAttached() {
		UUID id = movie("Heat");
		UUID tag = UUID.randomUUID();
		UUID genre = UUID.randomUUID();
		jdbc.update("insert into tag (id, name) values (?, 'comfort watch')", tag);
		jdbc.update("insert into genre (id, tmdb_genre_id, name) values (?, 80, 'Crime')", genre);
		jdbc.update("insert into entry_tag values (?, ?)", id, tag);
		jdbc.update("insert into entry_genre values (?, ?)", id, genre);
		jdbc.update("insert into entry_unknown_field values (?, 'releaseDate')", id);
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, current_date)", UUID.randomUUID(), id);
		UUID series = series("Lost");
		jdbc.update("insert into series_season values (?, 1, 24)", series);
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'FINISHED')", UUID.randomUUID(), series);

		jdbc.update("delete from entry where id in (?, ?)", id, series);

		for (String table : List.of("entry_tag", "entry_genre", "entry_unknown_field", "watch_event", "series_season",
				"watchthrough")) {
			assertThat(jdbc.queryForObject("select count(*) from " + table, Integer.class)).as(table).isZero();
		}
		// the labels themselves survive
		assertThat(jdbc.queryForObject("select count(*) from tag", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from genre", Integer.class)).isEqualTo(1);
	}

	@Test
	void sameTmdbIdTwiceIsAllowed() {
		movie("Heat", 949);
		movie("Heat", 949);
		assertThat(jdbc.queryForObject("select count(*) from entry where tmdb_id = 949", Integer.class)).isEqualTo(2);
	}

	@Test
	void visibleAndHiddenTagMayShareAName() {
		jdbc.update("insert into tag (id, name, hidden) values (?, 'secret', true)", UUID.randomUUID());
		jdbc.update("insert into tag (id, name, hidden) values (?, 'secret', false)", UUID.randomUUID());
		assertThatThrownBy(() -> jdbc.update("insert into tag (id, name, hidden) values (?, 'secret', false)",
				UUID.randomUUID())).isInstanceOf(DataIntegrityViolationException.class);
	}

	/** V2 (review R25): unique on (lower(name), hidden). */
	@Test
	void tagNamesAreUniqueIgnoringCasePerHiddenFlag() {
		jdbc.update("insert into tag (id, name, hidden) values (?, 'Secret', false)", UUID.randomUUID());
		jdbc.update("insert into tag (id, name, hidden) values (?, 'SECRET', true)", UUID.randomUUID());
		assertThatThrownBy(() -> jdbc.update("insert into tag (id, name, hidden) values (?, 'sEcReT', false)",
				UUID.randomUUID())).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void onlyOneInProgressWatchthroughPerEntry() {
		UUID id = series("Lost");
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'FINISHED')", UUID.randomUUID(), id);
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'FINISHED')", UUID.randomUUID(), id);
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'IN_PROGRESS')", UUID.randomUUID(), id);
		assertThatThrownBy(() -> jdbc.update(
				"insert into watchthrough (id, entry_id, status) values (?, ?, 'IN_PROGRESS')", UUID.randomUUID(), id))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void runtimeIsMovieOnly() {
		assertThatThrownBy(() -> jdbc.update(
				"insert into entry (id, type, title, runtime_minutes) values (?, 'SERIES', 'x', 40)", UUID.randomUUID()))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// V5: actors and roles (step 13)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void deletingAnEntryDeletesItsRolesAndKeepsTheActor() {
		UUID id = movie("Heat");
		UUID person = person(1158, "Al Pacino");
		role(id, person, "Lt. Vincent Hanna", 0);
		role(id, person, "Second role", 5);

		jdbc.update("delete from entry where id = ?", id);

		assertThat(jdbc.queryForObject("select count(*) from entry_cast", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from person", Integer.class)).isEqualTo(1);
	}

	@Test
	void anActorWithRolesCannotBeDeleted() {
		UUID person = person(1158, "Al Pacino");
		role(movie("Heat"), person, null, null);
		assertRefused("delete", () -> jdbc.update("delete from person where id = ?", person));
	}

	@Test
	void aTmdbPersonIsStoredOnceButActorsWithoutTmdbIdAreNot() {
		person(1158, "Al Pacino");
		assertRefused("the same TMDB person twice", () -> person(1158, "Al Pacino"));
		person(null, "Hand-made");
		person(null, "Hand-made");
		assertThat(jdbc.queryForObject("select count(*) from person where tmdb_person_id is null", Integer.class))
			.isEqualTo(2);
	}

	@Test
	void pictureUrlsMustBeHttpOrHttpsAndAtMost2000Characters() {
		UUID person = person(null, "Someone");
		for (String ok : List.of("https://example.org/a.jpg", "HTTP://example.org/a.jpg",
				"https://example.org/" + "a".repeat(2000 - 20))) {
			jdbc.update("update person set picture_url = ? where id = ?", ok, person);
		}
		for (String bad : List.of("javascript:alert(1)", "data:image/png;base64,AAAA", "ftp://example.org/a.jpg",
				"https://example.org/a b.jpg", "https://", "https://example.org/" + "a".repeat(2000 - 19))) {
			assertRefused(bad.length() > 100 ? "a URL of " + bad.length() + " characters" : bad,
					() -> jdbc.update("update person set picture_url = ? where id = ?", bad, person));
		}
	}

	@Test
	void actorAndRoleChecks() {
		UUID entry = movie("Heat");
		UUID person = person(null, "Someone");
		assertRefused("empty name", () -> person(null, ""));
		assertRefused("long name", () -> person(null, "a".repeat(301)));
		assertRefused("profile path", () -> jdbc.update(
				"update person set tmdb_profile_path = 'no-slash.jpg' where id = ?", person));
		jdbc.update("update person set tmdb_profile_path = '/abc.jpg' where id = ?", person);
		assertRefused("negative order", () -> role(entry, person, null, -1));
		assertRefused("long character", () -> role(entry, person, "a".repeat(201), 0));
		assertRefused("negative episode count", () -> jdbc.update(
				"insert into entry_cast (id, entry_id, person_id, episode_count) values (?, ?, ?, -1)",
				UUID.randomUUID(), entry, person));
		// no unique constraint on roles: the same role twice is allowed (the service skips a TMDB pick the entry has)
		role(entry, person, "Same", 0);
		role(entry, person, "Same", 0);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// V6: composer (step 15)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void composerNamesAreUniqueIgnoringCaseAndTmdbPersonsOnce() {
		composer("Howard Shore", 117);
		assertRefused("the same name in other case", () -> composer("HOWARD SHORE", null));
		assertRefused("the same TMDB person twice", () -> composer("Someone else", 117));
		composer("Hand-made one", null);
		composer("Hand-made two", null);
		assertThat(jdbc.queryForObject("select count(*) from composer", Integer.class)).isEqualTo(3);
	}

	@Test
	void composerChecksKeepTheDatabaseNoLooserThanTheApi() {
		assertRefused("empty name", () -> composer("", null));
		assertRefused("name too long", () -> composer("x".repeat(301), null));
		assertRefused("TMDB person id 0", () -> composer("Zero", 0));
		composer("x".repeat(300), null);
	}

	@Test
	void aComposerOfAnEntryIsKeptAndCannotBeDeleted() {
		UUID id = movie("Heat");
		UUID composer = composer("Elliot Goldenthal", 5581);
		jdbc.update("update entry set composer_id = ? where id = ?", composer, id);
		assertRefused("delete", () -> jdbc.update("delete from composer where id = ?", composer));
		jdbc.update("delete from entry where id = ?", id);
		assertThat(jdbc.queryForObject("select count(*) from composer", Integer.class)).isEqualTo(1);
		assertThat(fields.find("composer", false).orElseThrow().needsInput()).isFalse();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// V8: director and creator (step 20)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void filmmakerNamesAreUniqueIgnoringCaseAndTmdbPersonsOnce() {
		filmmaker("Lana Wachowski", 9339);
		assertRefused("the same name in other case", () -> filmmaker("LANA WACHOWSKI", null));
		assertRefused("the same TMDB person twice", () -> filmmaker("Someone else", 9339));
		filmmaker("Hand-made one", null);
		filmmaker("Hand-made two", null);
		assertThat(jdbc.queryForObject("select count(*) from filmmaker", Integer.class)).isEqualTo(3);
	}

	@Test
	void filmmakerChecksKeepTheDatabaseNoLooserThanTheApi() {
		assertRefused("empty name", () -> filmmaker("", null));
		assertRefused("name too long", () -> filmmaker("x".repeat(301), null));
		assertRefused("TMDB person id 0", () -> filmmaker("Zero", 0));
		filmmaker("x".repeat(300), null);
	}

	@Test
	void directorAndCreatorListsHoldAPersonOnceInOrderAndAreKeptOnlyByTheirEntry() {
		UUID movie = movie("The Matrix");
		UUID show = series("Game of Thrones");
		UUID lana = filmmaker("Lana Wachowski", 9339);
		UUID lilly = filmmaker("Lilly Wachowski", 9340);
		jdbc.update("insert into entry_director values (?, ?, 0)", movie, lana);
		jdbc.update("insert into entry_director values (?, ?, 1)", movie, lilly);
		assertRefused("the same director twice", () -> jdbc.update("insert into entry_director values (?, ?, 2)", movie, lana));
		assertRefused("a negative position", () -> jdbc.update("insert into entry_creator values (?, ?, -1)", show, lana));
		// one filmmaker in both lists (a creator who also directed a film)
		jdbc.update("insert into entry_creator values (?, ?, 0)", show, lana);
		assertRefused("an unknown filmmaker",
				() -> jdbc.update("insert into entry_creator values (?, ?, 1)", show, UUID.randomUUID()));
		assertRefused("delete a director", () -> jdbc.update("delete from filmmaker where id = ?", lilly));
		assertRefused("delete a creator", () -> jdbc.update("delete from filmmaker where id = ?", lana));

		jdbc.update("delete from entry where id in (?, ?)", movie, show);
		assertThat(jdbc.queryForObject("select count(*) from entry_director", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from entry_creator", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from filmmaker", Integer.class)).as("filmmakers are kept")
			.isEqualTo(2);
		jdbc.update("delete from filmmaker where id = ?", lilly);
	}

	@Test
	void directorAndCreatorNeverCreateATask() {
		assertThat(fields.find("director", false).orElseThrow().needsInput()).isFalse();
		assertThat(fields.find("creator", false).orElseThrow().needsInput()).isFalse();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// V9: studio and network (step 21)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void studioAndNetworkChecksKeepTheDatabaseNoLooserThanTheApi() {
		for (String table : List.of("studio", "network")) {
			assertRefused(table + ": empty name", () -> companyLabel(table, "", false, null));
			assertRefused(table + ": name too long", () -> companyLabel(table, "x".repeat(301), false, null));
			assertRefused(table + ": TMDB id 0", () -> companyLabel(table, "Zero", false, 0));
			assertRefused(table + ": no name", () -> companyLabel(table, null, false, null));
			companyLabel(table, "x".repeat(300), false, null);
		}
	}

	@Test
	void aTmdbStudioOrNetworkIsStoredOnceButNamesMayRepeatLikeGenres() {
		for (String table : List.of("studio", "network")) {
			companyLabel(table, "A24", false, 41077);
			assertRefused(table + ": the same TMDB id twice", () -> companyLabel(table, "Other", false, 41077));
			// closest reading (plan.md Feature 12, "As built"): no unique name, like genres (V2)
			companyLabel(table, "a24", false, null);
			companyLabel(table, "A24", false, 7);
			companyLabel(table, "A24", true, null);
			assertThat(jdbc.queryForObject("select count(*) from " + table + " where lower(name) = 'a24'", Integer.class))
				.isEqualTo(4);
		}
		// separate id spaces: the same number may be a company and a network
		assertThat(jdbc.queryForObject("select count(*) from network where tmdb_network_id = 41077", Integer.class))
			.isEqualTo(1);
	}

	@Test
	void studioAndNetworkLinksAreKeptOnlyByTheirEntryAndTheLabelsCannotBeDeleted() {
		UUID movie = movie("Moonlight");
		UUID show = series("Euphoria");
		UUID a24 = companyLabel("studio", "A24", false, 41077);
		UUID hbo = companyLabel("network", "HBO", false, 49);
		jdbc.update("insert into entry_studio values (?, ?)", movie, a24);
		jdbc.update("insert into entry_studio values (?, ?)", show, a24);
		jdbc.update("insert into entry_network values (?, ?)", show, hbo);
		assertRefused("the same studio twice", () -> jdbc.update("insert into entry_studio values (?, ?)", movie, a24));
		assertRefused("an unknown network",
				() -> jdbc.update("insert into entry_network values (?, ?)", show, UUID.randomUUID()));
		assertRefused("delete a used studio", () -> jdbc.update("delete from studio where id = ?", a24));
		assertRefused("delete a used network", () -> jdbc.update("delete from network where id = ?", hbo));

		jdbc.update("delete from entry where id in (?, ?)", movie, show);
		assertThat(jdbc.queryForObject("select count(*) from entry_studio", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from entry_network", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from studio where id = ?", Integer.class, a24)).as("kept")
			.isEqualTo(1);
		jdbc.update("delete from studio where id = ?", a24);
		jdbc.update("delete from network where id = ?", hbo);
	}

	@Test
	void studioAndNetworkNeverCreateATask() {
		assertThat(fields.find("studio", false).orElseThrow().needsInput()).isFalse();
		assertThat(fields.find("network", false).orElseThrow().needsInput()).isFalse();
	}

	private UUID companyLabel(String table, String name, boolean hidden, Integer tmdbId) {
		UUID id = UUID.randomUUID();
		String idColumn = table.equals("studio") ? "tmdb_company_id" : "tmdb_network_id";
		jdbc.update("insert into " + table + " (id, name, hidden, " + idColumn + ") values (?, ?, ?, ?)", id, name,
				hidden, tmdbId);
		return id;
	}

	private UUID filmmaker(String name, Integer tmdbPersonId) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into filmmaker (id, name, tmdb_person_id) values (?, ?, ?)", id, name, tmdbPersonId);
		return id;
	}

	private UUID composer(String name, Integer tmdbPersonId) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into composer (id, name, tmdb_person_id) values (?, ?, ?)", id, name, tmdbPersonId);
		return id;
	}

	/**
	 * The statement fails with a constraint violation; a savepoint keeps the test's transaction usable for the next
	 * statement (Postgres aborts a transaction after an error).
	 */
	private void assertRefused(String what, Runnable statement) {
		Savepoint savepoint = jdbc.execute((ConnectionCallback<Savepoint>) Connection::setSavepoint);
		assertThatThrownBy(statement::run).as(what).isInstanceOf(DataIntegrityViolationException.class);
		jdbc.execute((ConnectionCallback<Void>) c -> {
			c.rollback(savepoint);
			return null;
		});
	}

	/**
	 * V14 (step 28): the collection tables' CHECKs, keys and cascades; a link only between two collections of the same
	 * hidden flag (28.3a).
	 */
	@Test
	void collectionsCheckTheirTextsLinksAndMembersAndCascade() {
		UUID marvel = collection("Marvel");
		UUID phase = collection("Phase One");
		UUID other = collection("Marvel");
		assertThat(other).as("names are not unique").isNotEqualTo(marvel);
		assertRefused("empty name", () -> collection(""));
		assertRefused("name over 100", () -> collection("x".repeat(101)));
		collection("x".repeat(100));
		assertRefused("description over 2000", () -> jdbc.update(
				"insert into collection (id, name, description) values (?, 'x', ?)", UUID.randomUUID(),
				"d".repeat(2001)));
		UUID secret = UUID.randomUUID();
		jdbc.update("insert into collection (id, name, hidden) values (?, 'Secret', true)", secret);
		assertRefused("its own child", () -> jdbc.update(
				"insert into collection_child (parent_id, child_id, hidden) values (?, ?, false)", marvel, marvel));
		assertRefused("a normal parent of a hidden child", () -> jdbc.update(
				"insert into collection_child (parent_id, child_id, hidden) values (?, ?, false)", marvel, secret));
		assertRefused("a hidden parent of a normal child", () -> jdbc.update(
				"insert into collection_child (parent_id, child_id, hidden) values (?, ?, true)", secret, marvel));
		jdbc.update("insert into collection_child (parent_id, child_id, hidden) values (?, ?, false)", marvel, phase);
		assertRefused("the same link twice", () -> jdbc.update(
				"insert into collection_child (parent_id, child_id, hidden) values (?, ?, false)", marvel, phase));
		assertRefused("a linked collection's flag", () -> jdbc.update(
				"update collection set hidden = true where id = ?", phase));
		UUID thor = movie("Thor");
		jdbc.update("insert into collection_entry (collection_id, entry_id) values (?, ?)", phase, thor);
		jdbc.update("insert into collection_entry (collection_id, entry_id) values (?, ?)", marvel, thor);
		assertRefused("the same member twice", () -> jdbc.update(
				"insert into collection_entry (collection_id, entry_id) values (?, ?)", phase, thor));
		jdbc.update("insert into collection_reach (ancestor_id, descendant_id) values (?, ?)", marvel, phase);

		// a permanently deleted entry takes its memberships; a deleted collection its links, members and reach rows
		jdbc.update("delete from entry where id = ?", thor);
		assertThat(jdbc.queryForObject("select count(*) from collection_entry where entry_id = ?", Integer.class, thor))
			.isZero();
		jdbc.update("insert into collection_entry (collection_id, entry_id) values (?, ?)", phase, movie("Thor 2"));
		jdbc.update("delete from collection where id = ?", phase);
		for (String where : List.of("collection_child where ? in (parent_id, child_id)",
				"collection_entry where collection_id = ?", "collection_reach where ? in (ancestor_id, descendant_id)")) {
			assertThat(jdbc.queryForObject("select count(*) from " + where, Integer.class, phase)).as(where).isZero();
		}
		assertThat(jdbc.queryForObject("select count(*) from collection where id = ?", Integer.class, marvel))
			.isEqualTo(1);
	}

	private UUID collection(String name) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into collection (id, name) values (?, ?)", id, name);
		return id;
	}

	private UUID person(Integer tmdbPersonId, String name) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into person (id, tmdb_person_id, name) values (?, ?, ?)", id, tmdbPersonId, name);
		return id;
	}

	private void role(UUID entry, UUID person, String character, Integer order) {
		jdbc.update("insert into entry_cast (id, entry_id, person_id, character_name, billing_order)"
				+ " values (?, ?, ?, ?, ?)", UUID.randomUUID(), entry, person, character, order);
	}

	private UUID movie(String title) {
		return movie(title, null);
	}

	private UUID movie(String title, Integer tmdbId) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, tmdb_id) values (?, 'MOVIE', ?, ?)", id, title, tmdbId);
		return id;
	}

	private UUID series(String title) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title) values (?, 'SERIES', ?)", id, title);
		return id;
	}

}
