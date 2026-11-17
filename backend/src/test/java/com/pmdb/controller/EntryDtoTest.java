package com.pmdb.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.controller.dto.entry.EntryRequest;
import com.pmdb.controller.dto.entry.EntryResponse;
import com.pmdb.controller.dto.entry.FullEntryResponse;
import com.pmdb.controller.dto.label.FullLabelResponse;
import com.pmdb.controller.dto.label.LabelResponse;
import com.pmdb.controller.mapper.EntryMapper;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.EntryInput;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.model.field.FieldState;
import com.pmdb.security.SessionContext;
import com.pmdb.service.EntryService;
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

/**
 * Separate normal / full response DTOs: the normal ones have no hidden property, and a normal request's hidden value
 * never reaches the services.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class EntryDtoTest {

	@Autowired
	EntryMapper mapper;

	@Autowired
	EntryService entries;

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
		for (Class<?> type : new Class<?>[] { EntryResponse.class, LabelResponse.class }) {
			assertThat(Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName)).as(type.getSimpleName())
				.doesNotContain("hidden");
		}
		for (Class<?> type : new Class<?>[] { FullEntryResponse.class, FullLabelResponse.class }) {
			assertThat(Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName)).as(type.getSimpleName())
				.contains("hidden");
		}
	}

	@Test
	void normalModeJsonHasNoTraceOfHiddenData() {
		UUID id = seed();
		try {
			String normal = json.writeValueAsString(
					mapper.toView(SessionContext.NORMAL, entries.get(SessionContext.NORMAL, id)));
			assertThat(normal).doesNotContainIgnoringCase("hidden")
				.doesNotContain("secret label")
				.doesNotContain("Secret genre")
				.contains("comfort watch")
				.contains("Drama");

			String full = json
				.writeValueAsString(mapper.toView(SessionContext.FULL, entries.get(SessionContext.FULL, id)));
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
			EntryResponse n = (EntryResponse) mapper.toView(SessionContext.NORMAL,
					entries.get(SessionContext.NORMAL, id));
			assertThat(n.title()).isEqualTo("Lost");
			assertThat(n.status()).isEqualTo(EntryStatus.WATCHED);
			assertThat(n.fieldStates().get("originalTitle")).isEqualTo(FieldState.UNKNOWN);
			assertThat(n.fieldStates().get("releaseDate")).isEqualTo(FieldState.MISSING);
			assertThat(n.seasonCount()).isEqualTo(2);
			assertThat(n.totalEpisodes()).isEqualTo(47);
			assertThat(n.watchthroughStatus()).isEqualTo(WatchthroughStatus.FINISHED);
			assertThat(n.fieldStates()).containsEntry("seasonCount", FieldState.KNOWN)
				.doesNotContainKeys("runtimeMinutes", "lastWatched", "hidden");
		}
		finally {
			delete(id);
		}
	}

	@Test
	void normalRequestDropsHiddenSilently() {
		String body = "{\"title\":\"X\",\"hidden\":true,\"other\":1}";
		EntryRequest request = json.readValue(body, EntryRequest.class);
		assertThat(request.getPresentFields()).containsExactly("title");
		EntryInput normal = mapper.toInput(SessionContext.NORMAL, request);
		assertThat(normal.hidden()).isNull();
		assertThat(normal.present()).containsExactly("title");
		assertThat(mapper.toInput(SessionContext.FULL, request).hidden()).isTrue();
		// a malformed value is ignored in normal mode, and only rejected in full mode
		EntryRequest garbage = json.readValue("{\"hidden\":\"garbage\"}", EntryRequest.class);
		assertThat(mapper.toInput(SessionContext.NORMAL, garbage).hidden()).isNull();
		assertThatThrownBy(() -> mapper.toInput(SessionContext.FULL, garbage))
			.isInstanceOf(FieldValidationException.class);
	}

	@Test
	void presentNullAndAbsentAreDifferent() {
		EntryRequest request = json.readValue("{\"description\":null,\"unknownFields\":[\"releaseDate\"]}",
				EntryRequest.class);
		EntryInput input = mapper.toInput(SessionContext.NORMAL, request);
		assertThat(input.present()).containsExactly("description");
		assertThat(input.unknownFields()).containsExactly("releaseDate");
		assertThat(input.mentions("title")).isFalse();
	}

	private UUID seed() {
		return tx.execute(s -> {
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
		});
	}

	private void delete(UUID id) {
		jdbc.update("delete from entry where id = ?", id);
		jdbc.update("delete from tag where name in ('comfort watch', 'secret label')");
		jdbc.update("delete from genre where name in ('Drama', 'Secret genre')");
	}

}
