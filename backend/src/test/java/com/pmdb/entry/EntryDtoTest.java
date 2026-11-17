package com.pmdb.entry;

import static com.pmdb.auth.AuthTestSupport.as;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.auth.SessionContext;
import com.pmdb.entry.EntryDtos.EntryView;
import com.pmdb.entry.EntryDtos.EntryWrite;
import com.pmdb.entry.EntryDtos.FullEntry;
import com.pmdb.entry.EntryDtos.NormalEntry;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.field.FieldState;
import jakarta.persistence.EntityManager;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/** Separate normal / full DTOs: the normal ones have no hidden property, and a normal request can't carry one. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class EntryDtoTest {

	@Autowired
	EntryMapper mapper;

	@Autowired
	EntryRequestReader reader;

	@Autowired
	ObjectMapper json;

	@Autowired
	EntityManager em;

	@Autowired
	TransactionTemplate tx;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void normalDtoTypesHaveNoHiddenPropertyAtAll() {
		for (Class<?> type : new Class<?>[] { NormalEntry.class, EntryDtos.Label.class,
				EntryDtos.NormalEntryRequest.class }) {
			assertThat(Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName)).as(type.getSimpleName())
				.doesNotContain("hidden");
		}
		assertThat(Arrays.stream(FullEntry.class.getRecordComponents()).map(RecordComponent::getName))
			.contains("hidden");
	}

	@Test
	void normalModeJsonHasNoTraceOfHiddenData() {
		UUID id = seed();
		try {
			String normal = as(SessionContext.FULL, () -> tx.execute(s -> json.writeValueAsString(
					mapper.toView(SessionContext.NORMAL, em.find(Entry.class, id)))));
			assertThat(normal).doesNotContainIgnoringCase("hidden")
				.doesNotContain("secret label")
				.doesNotContain("Secret genre")
				.contains("comfort watch")
				.contains("Drama");

			String full = as(SessionContext.FULL, () -> tx.execute(
					s -> json.writeValueAsString(mapper.toView(SessionContext.FULL, em.find(Entry.class, id)))));
			assertThat(full).contains("\"hidden\":false").contains("secret label").contains("Secret genre");
		}
		finally {
			delete(id);
		}
	}

	@Test
	void fieldsAndComputedValuesAreMapped() {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, status) values (?, 'SERIES', 'Lost', 'WATCHED')", id);
		jdbc.update("insert into series_season values (?, 1, 24), (?, 2, 23)", id, id);
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'FINISHED')", UUID.randomUUID(), id);
		jdbc.update("insert into entry_unknown_field values (?, 'originalTitle')", id);
		try {
			EntryView view = tx.execute(s -> mapper.toView(SessionContext.NORMAL, em.find(Entry.class, id)));
			NormalEntry n = (NormalEntry) view;
			assertThat(n.title()).isEqualTo("Lost");
			assertThat(n.fields().get("status").value()).isEqualTo(EntryStatus.WATCHED);
			assertThat(n.fields().get("originalTitle").state()).isEqualTo(FieldState.UNKNOWN);
			assertThat(n.fields().get("releaseDate").state()).isEqualTo(FieldState.MISSING);
			assertThat(n.fields().get("seasonCount").value()).isEqualTo(2);
			assertThat(n.fields().get("totalEpisodes").value()).isEqualTo(47);
			assertThat(n.fields().get("watchthroughStatus").value()).isEqualTo("FINISHED");
			assertThat(n.fields()).doesNotContainKeys("runtimeMinutes", "lastWatched", "hidden");
		}
		finally {
			delete(id);
		}
	}

	@Test
	void normalRequestDropsHiddenSilently() {
		String body = "{\"fields\":{\"title\":{\"state\":\"KNOWN\",\"value\":\"X\"}},\"hidden\":true,\"other\":1}";
		EntryWrite normal = reader.read(SessionContext.NORMAL, json.readTree(body));
		assertThat(normal.hidden()).isNull();
		assertThat(normal.fields()).containsKey("title");
		EntryWrite full = reader.read(SessionContext.FULL, json.readTree(body));
		assertThat(full.hidden()).isTrue();
	}

	private UUID seed() {
		return as(SessionContext.FULL, () -> tx.execute(s -> {
			Tag visibleTag = new Tag("comfort watch", false);
			Tag hiddenTag = new Tag("secret label", true);
			Genre drama = new Genre(null, "Drama");
			Genre secret = new Genre(null, "Secret genre");
			secret.setHidden(true);
			em.persist(visibleTag);
			em.persist(hiddenTag);
			em.persist(drama);
			em.persist(secret);
			Entry e = new Entry(EntryType.MOVIE, "Heat");
			e.getTags().add(visibleTag);
			e.getTags().add(hiddenTag);
			e.getGenres().add(drama);
			e.getGenres().add(secret);
			em.persist(e);
			return e.getId();
		}));
	}

	private void delete(UUID id) {
		jdbc.update("delete from entry where id = ?", id);
		jdbc.update("delete from tag where name in ('comfort watch', 'secret label')");
		jdbc.update("delete from genre where name in ('Drama', 'Secret genre')");
	}

}
