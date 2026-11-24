package com.pmdb.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.RolePair;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Person;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.repository.spec.EntrySpecs;
import com.pmdb.repository.spec.VisibilitySpecs;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The hidden filter of the repository layer: every {@code SessionContext} method of the entry, label and watch-data
 * repositories, against real data. (Replaces step 3's VisibilityFilterTest, which tested the removed Hibernate
 * filter.)
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class VisibilitySpecsTest {

	static final SessionContext NORMAL = SessionContext.NORMAL;

	static final SessionContext FULL = SessionContext.FULL;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	EntryRepository entries;

	@Autowired
	TagRepository tags;

	@Autowired
	GenreRepository genres;

	@Autowired
	WatchEventRepository watchEvents;

	@Autowired
	SeriesSeasonRepository seasons;

	@Autowired
	WatchthroughRepository watchthroughs;

	UUID visible;

	UUID hidden;

	UUID visibleTrashed;

	UUID hiddenTrashed;

	@BeforeEach
	void seed() {
		wipe();
		visible = insert("Visible movie", false, false);
		hidden = insert("Hidden movie", true, false);
		visibleTrashed = insert("Visible trashed", false, true);
		hiddenTrashed = insert("Hidden trashed", true, true);
	}

	@Autowired
	PersonRepository people;

	@Autowired
	CastRoleRepository roles;

	@Autowired
	ComposerRepository composers;

	@Autowired
	FilmmakerRepository filmmakers;

	@Autowired
	StudioRepository studios;

	@Autowired
	NetworkRepository networks;

	@AfterEach
	void wipe() {
		jdbc.update("delete from entry");
		jdbc.update("delete from person");
		jdbc.update("delete from composer");
		jdbc.update("delete from filmmaker");
		jdbc.update("delete from tag");
		jdbc.update("delete from genre");
		jdbc.update("delete from studio");
		jdbc.update("delete from network");
	}

	// step 21: studios and networks follow the genres' rule

	@Test
	void studiosExistInNormalModeOnlyIfVisibleAndCarriedByAVisibleLiveEntry() {
		UUID shown = companyLabel("studio", "A24", false, 41077, visible, hidden);
		UUID secret = companyLabel("studio", "Secret Pictures", true, 2, visible);
		UUID onlyHidden = companyLabel("studio", "Only hidden", false, 3, hidden);
		UUID onlyTrashed = companyLabel("studio", "Only trashed", false, null, visibleTrashed, hiddenTrashed);
		UUID unused = companyLabel("studio", "Unused", false, null);

		assertThat(studios.search(NORMAL, null, 50)).extracting(l -> l.getId()).containsExactly(shown);
		assertThat(studios.search(NORMAL, "pictures", 50)).isEmpty();
		for (UUID id : List.of(secret, onlyHidden, onlyTrashed, unused)) {
			assertThat(studios.find(NORMAL, id)).as("normal mode doesn't find %s", id).isEmpty();
			assertThat(studios.find(FULL, id)).isPresent();
		}
		assertThat(studios.search(FULL, null, 50)).hasSize(5);
		assertThat(studios.findNamed(NORMAL, "secret pictures", true)).isEmpty();
		assertThat(studios.findNamed(FULL, "secret pictures", true)).isPresent();
		assertThat(studios.findNamed(NORMAL, "only HIDDEN", false)).as("residual risk 6, like genres").isPresent();
		// link-only: hidden or not, by TMDB id
		assertThat(studios.findForLinking(NORMAL, 2)).map(l -> l.getId()).contains(secret);
		// the backfill candidates: normal mode only the visible ones
		assertThat(studios.findWithoutTmdbId(NORMAL, "only trashed")).isEmpty();
		assertThat(studios.findWithoutTmdbId(FULL, "ONLY TRASHED")).extracting(l -> l.getId())
			.containsExactly(onlyTrashed);
		assertThat(studios.tmdbIdsHiddenFrom(NORMAL, List.of(41077, 2, 3, 99))).containsExactly(2);
		assertThat(studios.tmdbIdsHiddenFrom(FULL, List.of(41077, 2))).isEmpty();
	}

	@Test
	void networksExistInNormalModeOnlyIfVisibleAndCarriedByAVisibleLiveEntry() {
		UUID shown = companyLabel("network", "HBO", false, 49, visible);
		UUID secret = companyLabel("network", "Secret TV", true, 2, visible);
		UUID onlyHidden = companyLabel("network", "Only hidden", false, 3, hidden);
		UUID onlyTrashed = companyLabel("network", "Only trashed", false, null, visibleTrashed);
		UUID unused = companyLabel("network", "Unused", false, 5);

		assertThat(networks.search(NORMAL, "", 50)).extracting(l -> l.getId()).containsExactly(shown);
		for (UUID id : List.of(secret, onlyHidden, onlyTrashed, unused)) {
			assertThat(networks.find(NORMAL, id)).isEmpty();
			assertThat(networks.find(FULL, id)).isPresent();
		}
		assertThat(networks.search(FULL, "", 50)).hasSize(5);
		assertThat(networks.findNamed(NORMAL, "SECRET tv", true)).isEmpty();
		assertThat(networks.findForLinking(NORMAL, 2)).map(l -> l.getId()).contains(secret);
		assertThat(networks.findWithoutTmdbId(NORMAL, "only trashed")).isEmpty();
		assertThat(networks.tmdbIdsHiddenFrom(NORMAL, List.of(49, 2))).containsExactly(2);
		assertThat(networks.tmdbIdsHiddenFrom(FULL, List.of(49, 2))).isEmpty();
	}

	private UUID companyLabel(String table, String name, boolean isHidden, Integer tmdbId, UUID... entryIds) {
		UUID id = UUID.randomUUID();
		String idColumn = table.equals("studio") ? "tmdb_company_id" : "tmdb_network_id";
		jdbc.update("insert into " + table + " (id, name, hidden, " + idColumn + ") values (?, ?, ?, ?)", id, name,
				isHidden, tmdbId);
		for (UUID e : entryIds) {
			jdbc.update("insert into entry_" + table + " values (?, ?)", e, id);
		}
		return id;
	}

	@Test
	void composersExistInNormalModeOnlyIfAVisibleLiveEntryNamesThem() {
		UUID shown = composer("Shown composer", 1, visible, hidden);
		UUID onlyHidden = composer("Only hidden", 2, hidden);
		UUID onlyTrashed = composer("Only trashed", 3, visibleTrashed, hiddenTrashed);
		UUID unused = composer("Unused composer", null);

		assertThat(composers.search(NORMAL, "", 50)).extracting(c -> c.getId()).containsExactly(shown);
		assertThat(composers.search(NORMAL, "only", 50)).isEmpty();
		assertThat(composers.findAllVisible(NORMAL)).extracting(c -> c.getId()).containsExactly(shown);
		assertThat(composers.search(FULL, "", 50)).extracting(c -> c.getId())
			.containsExactly(onlyHidden, onlyTrashed, shown, unused);
		assertThat(composers.search(FULL, "COMPOSER", 1)).extracting(c -> c.getId()).containsExactly(shown);
		assertThat(composers.findAllVisible(FULL)).hasSize(4);

		// link-only: every composer, whether the session may see it or not
		assertThat(composers.findForLinking(NORMAL, 2)).map(c -> c.getId()).contains(onlyHidden);
		assertThat(composers.findForLinking(NORMAL, "ONLY TRASHED")).map(c -> c.getId()).contains(onlyTrashed);
		assertThat(composers.findForLinking(NORMAL, "nobody")).isEmpty();
		assertThatThrownBy(() -> composers.search(null, "", 5)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> composers.findForLinking(null, 2)).isInstanceOf(NullPointerException.class);
	}

	@Test
	void filmmakersExistInNormalModeOnlyIfAVisibleLiveEntryNamesThem() {
		UUID show = jdbc.queryForObject("insert into entry (id, type, title) values (gen_random_uuid(), 'SERIES', 'Show')"
				+ " returning id", UUID.class);
		UUID director = filmmaker("Shown director", 1, "entry_director", visible, hidden);
		UUID creator = filmmaker("Shown creator", 2, "entry_creator", show);
		UUID onlyHidden = filmmaker("Only hidden", 3, "entry_director", hidden);
		UUID onlyTrashed = filmmaker("Only trashed", 4, "entry_director", visibleTrashed, hiddenTrashed);
		UUID unused = filmmaker("Unused filmmaker", null, "entry_director");
		// in both lists: once, by its visible list
		UUID both = filmmaker("Both lists", 5, "entry_creator", show);
		jdbc.update("insert into entry_director values (?, ?, 1)", hidden, both);

		assertThat(filmmakers.search(NORMAL, "", 50)).extracting(f -> f.getId())
			.containsExactly(both, creator, director);
		assertThat(filmmakers.search(NORMAL, "only", 50)).isEmpty();
		assertThat(filmmakers.search(NORMAL, "SHOWN", 1)).extracting(f -> f.getId()).containsExactly(creator);
		assertThat(filmmakers.findAllVisible(NORMAL)).extracting(f -> f.getId()).containsExactly(both, creator, director);
		assertThat(filmmakers.search(FULL, "", 50)).extracting(f -> f.getId())
			.containsExactly(both, onlyHidden, onlyTrashed, creator, director, unused);
		assertThat(filmmakers.findAllVisible(FULL)).hasSize(6);

		// link-only: every filmmaker, whether the session may see it or not
		assertThat(filmmakers.findForLinking(NORMAL, 3)).map(f -> f.getId()).contains(onlyHidden);
		assertThat(filmmakers.findForLinking(NORMAL, "ONLY TRASHED")).map(f -> f.getId()).contains(onlyTrashed);
		assertThat(filmmakers.findForLinking(NORMAL, "nobody")).isEmpty();
		assertThatThrownBy(() -> filmmakers.search(null, "", 5)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> filmmakers.findForLinking(null, 3)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> VisibilitySpecs.filmmakerVisibleTo(null)).isInstanceOf(NullPointerException.class);
	}

	private UUID filmmaker(String name, Integer tmdbPersonId, String list, UUID... entryIds) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into filmmaker (id, name, tmdb_person_id) values (?, ?, ?)", id, name, tmdbPersonId);
		for (UUID e : entryIds) {
			jdbc.update("insert into " + list + " values (?, ?, 0)", e, id);
		}
		return id;
	}

	private UUID composer(String name, Integer tmdbPersonId, UUID... entryIds) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into composer (id, name, tmdb_person_id) values (?, ?, ?)", id, name, tmdbPersonId);
		for (UUID e : entryIds) {
			jdbc.update("update entry set composer_id = ? where id = ?", id, e);
		}
		return id;
	}

	private UUID insert(String title, boolean isHidden, boolean trashed) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, hidden, deleted_at) values (?, 'MOVIE', ?, ?, ?)", id, title,
				isHidden, trashed ? java.sql.Timestamp.from(java.time.Instant.now()) : null);
		return id;
	}

	private UUID tag(String name, boolean isHidden, UUID... entryIds) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into tag (id, name, hidden) values (?, ?, ?)", id, name, isHidden);
		for (UUID e : entryIds) {
			jdbc.update("insert into entry_tag values (?, ?)", e, id);
		}
		return id;
	}

	private List<UUID> live(SessionContext ctx) {
		return entries.findLive(ctx, Specification.unrestricted(), PageRequest.of(0, 50, Sort.by("title")))
			.map(Entry::getId)
			.getContent();
	}

	@Test
	void normalSessionNeverSeesHiddenEntries() {
		assertThat(entries.findLive(NORMAL, hidden)).isEmpty();
		assertThat(entries.findLive(NORMAL, visible)).isPresent();
		assertThat(live(NORMAL)).containsExactly(visible);
		assertThat(entries.findLive(NORMAL, Specification.unrestricted(), PageRequest.of(0, 1)).getTotalElements())
			.isEqualTo(1);
		assertThat(entries.findInTrash(NORMAL, hiddenTrashed)).isEmpty();
		assertThat(entries.findTrash(NORMAL, PageRequest.of(0, 50)).map(Entry::getId)).containsExactly(visibleTrashed);
	}

	@Test
	void fullSessionSeesEverything() {
		assertThat(entries.findLive(FULL, hidden)).isPresent();
		assertThat(live(FULL)).containsExactly(hidden, visible);
		assertThat(entries.findInTrash(FULL, hiddenTrashed)).isPresent();
		assertThat(entries.findTrash(FULL, PageRequest.of(0, 50)).getTotalElements()).isEqualTo(2);
	}

	@Test
	void liveAndTrashNeverMix() {
		assertThat(entries.findLive(FULL, visibleTrashed)).isEmpty();
		assertThat(entries.findInTrash(FULL, visible)).isEmpty();
		assertThat(entries.deletePermanently(FULL, visible)).isFalse();
	}

	@Test
	void aMissingSessionContextIsAnErrorNeverFullAccess() {
		assertThatThrownBy(() -> entries.findLive(null, hidden)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> VisibilitySpecs.tagVisibleTo(null)).isInstanceOf(NullPointerException.class);
	}

	@Test
	void permanentDeletesOnlyReachWhatTheSessionSees() {
		assertThat(entries.deletePermanently(NORMAL, hiddenTrashed)).isFalse();
		assertThat(entries.emptyTrash(NORMAL)).isEqualTo(1);
		assertThat(jdbc.queryForList("select id from entry", UUID.class)).containsExactlyInAnyOrder(visible, hidden,
				hiddenTrashed);
		assertThat(entries.deletePermanently(FULL, hiddenTrashed)).isTrue();
	}

	@Test
	void specsCompose() {
		UUID needsStatus = insert("Needs status", false, false);
		jdbc.update("update entry set status = 'WATCHED' where id = ?", visible);
		UUID unknownStatus = insert("Unknown status", false, false);
		jdbc.update("insert into entry_unknown_field values (?, 'status')", unknownStatus);
		var filter = Specification.where(EntrySpecs.quickFilter(com.pmdb.model.enums.EntryListFilter.STATUS_NEEDS_INPUT));
		assertThat(entries.findLive(NORMAL, filter, PageRequest.of(0, 50)).map(Entry::getId))
			.containsExactly(needsStatus);
		assertThat(entries.findLive(FULL, filter, PageRequest.of(0, 50)).map(Entry::getId))
			.containsExactlyInAnyOrder(needsStatus, hidden);
		var onlyHidden = Specification.where(EntrySpecs.hiddenIs(true));
		assertThat(entries.findLive(FULL, onlyHidden, PageRequest.of(0, 50)).map(Entry::getId)).containsExactly(hidden);
	}

	@Test
	void labelsAreVisibleOnlyIfNotHiddenAndUsedByAVisibleLiveEntry() {
		UUID used = tag("used", false, visible);
		UUID hiddenTag = tag("hidden tag", true, visible);
		UUID onHiddenEntry = tag("on hidden entry", false, hidden);
		UUID inTrash = tag("in trash", false, visibleTrashed);
		UUID unused = tag("unused", false);

		assertThat(tags.search(NORMAL, null, 50)).extracting(Tag::getId).containsExactly(used);
		assertThat(tags.search(NORMAL, "USE", 50)).extracting(Tag::getId).containsExactly(used);
		assertThat(tags.find(NORMAL, hiddenTag)).isEmpty();
		assertThat(tags.find(NORMAL, onHiddenEntry)).isEmpty();
		assertThat(tags.find(NORMAL, inTrash)).isEmpty();
		assertThat(tags.find(NORMAL, unused)).isEmpty();
		assertThat(tags.findNamed(NORMAL, "hidden tag", true)).isEmpty();

		assertThat(tags.search(FULL, null, 50)).hasSize(5);
		assertThat(tags.find(FULL, hiddenTag)).isPresent();
		assertThat(tags.findNamed(FULL, "hidden tag", true)).isPresent();
		assertThat(tags.search(FULL, null, 2)).hasSize(2);
	}

	@Test
	void hiddenGenresStayHidden() {
		UUID secret = UUID.randomUUID();
		jdbc.update("insert into genre (id, name, hidden) values (?, 'Secret', true)", secret);
		jdbc.update("insert into entry_genre values (?, ?)", visible, secret);
		assertThat(genres.search(NORMAL, null, 50)).isEmpty();
		assertThat(genres.find(NORMAL, secret)).isEmpty();
		assertThat(genres.findNamed(NORMAL, "Secret", true)).isEmpty();
		assertThat(genres.search(FULL, null, 50)).hasSize(1);
	}

	@Test
	void watchDataOfHiddenEntriesIsNeverReturnedInNormalMode() {
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, current_date)", UUID.randomUUID(),
				hidden);
		jdbc.update("insert into series_season values (?, 1, 10)", hidden);
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'FINISHED')", UUID.randomUUID(),
				hidden);
		List<UUID> ids = List.of(hidden, visible);
		assertThat(watchEvents.lastWatched(NORMAL, ids)).isEmpty();
		assertThat(seasons.totals(NORMAL, ids)).isEmpty();
		assertThat(seasons.findForEntries(NORMAL, ids)).isEmpty();
		assertThat(watchthroughs.statuses(NORMAL, ids)).isEmpty();
		assertThat(seasons.findForEntries(FULL, ids)).singleElement()
			.satisfies(s -> assertThat(s.getEntryId()).isEqualTo(hidden));
		assertThat(watchEvents.lastWatched(FULL, ids)).hasSize(1);
		assertThat(seasons.totals(FULL, ids)).singleElement().satisfies(t -> {
			assertThat(t.seasonCount()).isEqualTo(1);
			assertThat(t.totalEpisodes()).isEqualTo(10);
		});
		assertThat(watchthroughs.statuses(FULL, ids)).hasSize(1);
	}

	/** Review R24: rows reached through their entry are filtered with the entry's normal-mode predicate. */
	@Test
	void ownerVisibleToHidesRowsOfHiddenEntriesInNormalModeOnly() {
		UUID ofVisible = watchEvent(visible, "2026-01-01");
		UUID ofHidden = watchEvent(hidden, "2026-01-02");
		Specification<WatchEvent> normal = (root, query, cb) -> VisibilitySpecs.ownerVisibleTo(NORMAL,
				root.get("entry"), cb);
		Specification<WatchEvent> full = (root, query, cb) -> VisibilitySpecs.ownerVisibleTo(FULL, root.get("entry"),
				cb);
		assertThat(watchEvents.findAll(normal)).extracting(WatchEvent::getId).containsExactly(ofVisible);
		assertThat(watchEvents.findAll(full)).extracting(WatchEvent::getId).containsExactlyInAnyOrder(ofVisible, ofHidden);
		assertThat(watchEvents.count(normal)).isEqualTo(1);
		Specification<WatchEvent> missing = (root, query, cb) -> VisibilitySpecs.ownerVisibleTo(null, root.get("entry"),
				cb);
		assertThatThrownBy(() -> watchEvents.findAll(missing)).isInstanceOf(NullPointerException.class);
	}

	@Test
	void everyWatchDataMethodHidesTheRowsOfHiddenEntriesInNormalMode() {
		UUID event = watchEvent(hidden, "2026-01-02");
		UUID running = watchthrough(hidden, "IN_PROGRESS");
		jdbc.update("insert into series_season values (?, 1, 10)", hidden);

		assertThat(watchEvents.findForEntry(NORMAL, hidden)).isEmpty();
		assertThat(watchEvents.findOwned(NORMAL, hidden, event)).isEmpty();
		assertThat(watchthroughs.findForEntry(NORMAL, hidden)).isEmpty();
		assertThat(watchthroughs.findOwned(NORMAL, hidden, running)).isEmpty();
		assertThat(watchthroughs.findRunning(NORMAL, hidden)).isEmpty();
		assertThat(watchthroughs.findAllRunning(NORMAL)).isEmpty();
		assertThat(seasons.findForEntry(NORMAL, hidden)).isEmpty();

		assertThat(watchEvents.findForEntry(FULL, hidden)).extracting(WatchEvent::getId).containsExactly(event);
		assertThat(watchEvents.findOwned(FULL, hidden, event)).isPresent();
		assertThat(watchthroughs.findForEntry(FULL, hidden)).extracting(Watchthrough::getId).containsExactly(running);
		assertThat(watchthroughs.findOwned(FULL, hidden, running)).isPresent();
		assertThat(watchthroughs.findRunning(FULL, hidden)).isPresent();
		assertThat(watchthroughs.findAllRunning(FULL)).extracting(Watchthrough::getId).containsExactly(running);
		assertThat(seasons.findForEntry(FULL, hidden)).hasSize(1);
		// an event or watchthrough is only reachable through its own entry
		assertThat(watchEvents.findOwned(FULL, visible, event)).isEmpty();
		assertThat(watchthroughs.findOwned(FULL, visible, running)).isEmpty();
	}

	@Test
	void watchDataQueriesKeepTheirOrderAndAggregates() {
		UUID older = watchEvent(visible, "2026-01-01");
		UUID newer = watchEvent(visible, "2026-03-01");
		watchEvent(hidden, "2026-05-01");
		UUID finished = watchthrough(visible, "FINISHED");
		UUID abandoned = watchthrough(visible, "ABANDONED");
		UUID visibleRunning = watchthrough(visible, "IN_PROGRESS");
		jdbc.update("update watchthrough set created_at = now() - interval '2 days' where id = ?", finished);
		jdbc.update("update watchthrough set created_at = now() - interval '1 day' where id = ?", abandoned);
		jdbc.update("insert into series_season values (?, 2, 8), (?, 1, 10)", visible, visible);
		UUID trashedRunning = watchthrough(visibleTrashed, "IN_PROGRESS");
		jdbc.update("update watchthrough set created_at = now() + interval '1 day' where id = ?", trashedRunning);

		assertThat(watchEvents.findForEntry(NORMAL, visible)).extracting(WatchEvent::getId).containsExactly(newer, older);
		assertThat(watchEvents.lastWatched(NORMAL, List.of(visible, hidden))).singleElement().satisfies(r -> {
			assertThat(r.entryId()).isEqualTo(visible);
			assertThat(r.lastWatched()).isEqualTo(java.time.LocalDate.parse("2026-03-01"));
		});
		assertThat(watchthroughs.findForEntry(NORMAL, visible)).extracting(Watchthrough::getId)
			.containsExactly(visibleRunning, abandoned, finished);
		assertThat(watchthroughs.statuses(NORMAL, List.of(visible))).hasSize(3);
		assertThat(watchthroughs.findRunning(NORMAL, visible)).map(Watchthrough::getId).contains(visibleRunning);
		assertThat(watchthroughs.findAllRunning(FULL)).extracting(Watchthrough::getId)
			.containsExactly(visibleRunning)
			.doesNotContain(trashedRunning);
		assertThat(seasons.findForEntry(NORMAL, visible)).extracting(s -> s.getSeasonNumber()).containsExactly(1, 2);
		assertThat(seasons.totals(NORMAL, List.of(visible))).singleElement().satisfies(t -> {
			assertThat(t.seasonCount()).isEqualTo(2);
			assertThat(t.totalEpisodes()).isEqualTo(18);
		});
		assertThat(watchEvents.lastWatched(NORMAL, List.of())).isEmpty();
		assertThat(seasons.totals(NORMAL, List.of())).isEmpty();
		assertThat(watchthroughs.statuses(NORMAL, List.of())).isEmpty();
	}

	@Test
	void hiddenTmdbGenreIdsAreOnlyReportedToNormalMode() {
		jdbc.update("insert into genre (id, name, hidden, tmdb_genre_id) values (?, 'Crime', true, 80)", UUID.randomUUID());
		jdbc.update("insert into genre (id, name, hidden, tmdb_genre_id) values (?, 'Drama', false, 18)",
				UUID.randomUUID());
		assertThat(genres.tmdbGenreIdsHiddenFrom(NORMAL, List.of(80, 18, 99))).containsExactly(80);
		assertThat(genres.tmdbGenreIdsHiddenFrom(FULL, List.of(80, 18, 99))).isEmpty();
		assertThat(genres.tmdbGenreIdsHiddenFrom(NORMAL, List.of())).isEmpty();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Actors and roles (step 13): personVisibleTo, personHiddenFrom, castVisibleTo
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void actorsExistInNormalModeOnlyIfNotHiddenAndOnAVisibleLiveEntry() {
		UUID onVisible = person(1, "On visible", false);
		role(visible, onVisible, "A", 0);
		UUID hiddenActor = person(2, "Hidden actor", true);
		role(visible, hiddenActor, "B", 1);
		UUID onlyOnHidden = person(3, "Only on hidden", false);
		role(hidden, onlyOnHidden, "C", 0);
		UUID onlyInTrash = person(4, "Only in trash", false);
		role(visibleTrashed, onlyInTrash, "D", 0);
		UUID hiddenAndVisible = person(5, "On hidden and visible", false);
		role(hidden, hiddenAndVisible, "E", 0);
		role(visible, hiddenAndVisible, "F", 2);
		UUID noRole = person(6, "Without role", false);

		assertThat(people.find(NORMAL, onVisible)).isPresent();
		assertThat(people.find(NORMAL, hiddenAndVisible)).isPresent();
		for (UUID none : List.of(hiddenActor, onlyOnHidden, onlyInTrash, noRole)) {
			assertThat(people.find(NORMAL, none)).as(none.toString()).isEmpty();
		}
		// by name: "On hidden and visible" before "On visible"
		assertThat(people.search(NORMAL, null, 50)).extracting(Person::getId)
			.containsExactly(hiddenAndVisible, onVisible);
		assertThat(people.search(NORMAL, "VISIBLE", 50)).extracting(Person::getId)
			.containsExactly(hiddenAndVisible, onVisible);
		assertThat(people.findAllVisible(NORMAL)).extracting(Person::getId).containsExactly(hiddenAndVisible, onVisible);

		// full mode: every actor, also without a role
		assertThat(people.findAllVisible(FULL)).hasSize(6);
		assertThat(people.find(FULL, noRole)).isPresent();
		assertThat(people.search(FULL, null, 2)).hasSize(2);

		// the TMDB cast's filter: only the hidden flag counts, only in normal mode
		assertThat(people.tmdbPersonIdsHiddenFrom(NORMAL, List.of(1, 2, 3, 99))).containsExactly(2);
		assertThat(people.tmdbPersonIdsHiddenFrom(FULL, List.of(1, 2, 3))).isEmpty();
		assertThat(people.tmdbPersonIdsHiddenFrom(NORMAL, List.of())).isEmpty();

		// linking finds a TMDB person whether hidden or not, in either mode
		assertThat(people.findForLinking(NORMAL, 2)).map(Person::getId).contains(hiddenActor);
		assertThat(people.findForLinking(NORMAL, 3)).map(Person::getId).contains(onlyOnHidden);
		assertThat(people.findForLinking(NORMAL, 99)).isEmpty();
		assertThatThrownBy(() -> people.findForLinking(null, 2)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> people.find(null, onVisible)).isInstanceOf(NullPointerException.class);
	}

	@Test
	void rolesAreVisibleOnlyOnVisibleEntriesWithAnActorThatIsNotHidden() {
		UUID actor = person(1, "Actor", false);
		UUID hiddenActor = person(2, "Hidden actor", true);
		UUID shown = role(visible, actor, "Shown", 1);
		UUID first = role(visible, actor, "First", 0);
		UUID ofHiddenActor = role(visible, hiddenActor, "Of hidden actor", 2);
		UUID onHidden = role(hidden, actor, "On hidden entry", 0);
		UUID inTrash = role(visibleTrashed, actor, "In trash", 0);
		UUID noOrder = role(visible, actor, "No order", null);

		assertThat(roles.findForEntry(NORMAL, visible)).extracting(CastRole::getId).containsExactly(first, shown, noOrder);
		assertThat(roles.findForEntry(FULL, visible)).extracting(CastRole::getId)
			.containsExactly(first, shown, ofHiddenActor, noOrder);
		assertThat(roles.findForEntry(NORMAL, hidden)).isEmpty();
		assertThat(roles.findForEntry(FULL, hidden)).extracting(CastRole::getId).containsExactly(onHidden);

		assertThat(roles.findOwned(NORMAL, visible, shown)).isPresent();
		assertThat(roles.findOwned(NORMAL, visible, ofHiddenActor)).isEmpty();
		assertThat(roles.findOwned(NORMAL, hidden, onHidden)).isEmpty();
		assertThat(roles.findOwned(FULL, visible, ofHiddenActor)).isPresent();
		// a role is only reachable through its own entry
		assertThat(roles.findOwned(FULL, visible, onHidden)).isEmpty();

		assertThat(roles.findForPerson(NORMAL, actor)).extracting(CastRole::getId).containsExactly(first, shown, noOrder);
		assertThat(roles.findForPerson(FULL, actor)).extracting(CastRole::getId)
			.containsExactlyInAnyOrder(first, shown, noOrder, onHidden)
			.doesNotContain(inTrash);
		assertThat(roles.findForPerson(NORMAL, hiddenActor)).isEmpty();

		assertThat(roles.findAllVisible(NORMAL)).extracting(CastRole::getId)
			.containsExactlyInAnyOrder(first, shown, noOrder, inTrash);
		assertThat(roles.findAllVisible(FULL)).hasSize(6);

		// the duplicate skip sees every role of the entry, also a hidden actor's (review R60: actor and character)
		assertThat(roles.rolePairsOf(NORMAL, visible)).extracting(RolePair::character)
			.containsExactlyInAnyOrder("Shown", "First", "Of hidden actor", "No order");
		assertThat(roles.rolePairsOf(NORMAL, visible)).filteredOn(p -> p.character().equals("Of hidden actor"))
			.extracting(RolePair::personId)
			.containsExactly(hiddenActor);
		assertThatThrownBy(() -> roles.rolePairsOf(null, visible)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> roles.findForEntry(null, visible)).isInstanceOf(NullPointerException.class);
	}

	private UUID person(int tmdbPersonId, String name, boolean isHidden) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into person (id, tmdb_person_id, name, hidden) values (?, ?, ?, ?)", id, tmdbPersonId, name,
				isHidden);
		return id;
	}

	private UUID role(UUID entryId, UUID personId, String character, Integer order) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry_cast (id, entry_id, person_id, character_name, billing_order)"
				+ " values (?, ?, ?, ?, ?)", id, entryId, personId, character, order);
		return id;
	}

	private UUID watchEvent(UUID entryId, String watchedOn) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, cast(? as date))", id, entryId,
				watchedOn);
		return id;
	}

	private UUID watchthrough(UUID entryId, String status) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, ?)", id, entryId, status);
		return id;
	}

}
