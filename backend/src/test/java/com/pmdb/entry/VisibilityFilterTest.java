package com.pmdb.entry;

import static com.pmdb.auth.AuthTestSupport.as;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.auth.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.enums.EntryType;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The central hidden filter (Hibernate {@code visibleOnly}, switched per transaction from the request's
 * SessionContext) and the explicit checks of the repository layer.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class VisibilityFilterTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	EntityManager em;

	@Autowired
	TransactionTemplate tx;

	@Autowired
	EntryRepository entries;

	UUID visible;

	UUID hidden;

	@BeforeEach
	void seed() {
		visible = insert("Visible movie", false);
		hidden = insert("Hidden movie", true);
	}

	@AfterEach
	void clean() {
		jdbc.update("delete from entry where id in (?, ?)", visible, hidden);
	}

	private UUID insert(String title, boolean isHidden) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, hidden) values (?, 'MOVIE', ?, ?)", id, title, isHidden);
		return id;
	}

	private List<UUID> allIds() {
		return tx.execute(s -> em.createQuery("select e.id from Entry e where e.id in (:ids)", UUID.class)
			.setParameter("ids", List.of(visible, hidden))
			.getResultList());
	}

	private Entry find(UUID id) {
		return tx.execute(s -> em.find(Entry.class, id));
	}

	@Test
	void normalSessionNeverSeesHiddenEntriesEvenWithoutAnExplicitCondition() {
		as(SessionContext.NORMAL, () -> {
			assertThat(allIds()).containsExactly(visible);
			assertThat(find(hidden)).isNull();
			assertThat(find(visible)).isNotNull();
			return null;
		});
	}

	@Test
	void noSessionAtAllIsTreatedLikeNormalMode() {
		assertThat(allIds()).containsExactly(visible);
		assertThat(find(hidden)).isNull();
	}

	@Test
	void fullSessionSeesEverything() {
		as(SessionContext.FULL, () -> {
			assertThat(allIds()).containsExactlyInAnyOrder(visible, hidden);
			assertThat(find(hidden)).isNotNull();
			return null;
		});
	}

	@Test
	void repositoryFiltersExplicitlyFromItsSessionContextParameter() {
		// explicit check: even inside a full request, a NORMAL context passed to the repository hides the entry
		as(SessionContext.FULL, () -> {
			assertThat(entries.find(SessionContext.NORMAL, hidden)).isEmpty();
			assertThat(entries.find(SessionContext.FULL, hidden)).isPresent();
			return null;
		});
		as(SessionContext.NORMAL, () -> {
			assertThat(entries.find(SessionContext.NORMAL, hidden)).isEmpty();
			assertThat(entries.find(SessionContext.NORMAL, visible)).isPresent();
			// safety net: a FULL context passed in a normal request still can't reveal it
			assertThat(entries.find(SessionContext.FULL, hidden)).isEmpty();
			return null;
		});
	}

	@Test
	void normalModePersistIsAlwaysVisible() {
		Entry saved = as(SessionContext.NORMAL, () -> tx.execute(s -> {
			Entry e = new Entry(EntryType.MOVIE, "New");
			e.setHidden(true);
			return entries.persist(SessionContext.NORMAL, e);
		}));
		assertThat(jdbc.queryForObject("select hidden from entry where id = ?", Boolean.class, saved.getId())).isFalse();
		jdbc.update("delete from entry where id = ?", saved.getId());
	}

}
