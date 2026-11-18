package com.pmdb.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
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

	@AfterEach
	void wipe() {
		jdbc.update("delete from entry");
		jdbc.update("delete from tag");
		jdbc.update("delete from genre");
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
