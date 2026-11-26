package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.SessionContext;
import com.pmdb.model.TaskInbox;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.field.FieldMetadata;
import com.pmdb.repository.EntryRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tasks follow the field configuration in the code, not the schema version (plan.md, Feature 1): the app here runs
 * with a field configuration in which {@code posterPath} needs input (as if its {@code @EntryField} said
 * {@code needsInput = true}), on the same schema as always. Entries that already exist without a poster have a
 * poster task at once, with no migration; with the configuration as shipped they have none. Every test rolls back.
 */
@Import({ TestcontainersConfiguration.class, NeedsInputConfigurationTest.PosterNeedsInput.class })
@SpringBootTest
@Transactional
class NeedsInputConfigurationTest {

	@Autowired
	TaskService tasks;

	@Autowired
	FieldMetadataService metadata;

	@Autowired
	FieldStateService fieldStates;

	@Autowired
	EntryRepository entryRepository;

	@Autowired
	EntryService entries;

	@Autowired
	JdbcTemplate jdbc;

	private UUID withoutPoster;

	private UUID withPoster;

	@BeforeEach
	void existingEntries() {
		jdbc.update("delete from entry"); // rolled back with the test
		// rows written straight into the table, as they are on a database the app ran on before the change;
		// every field that needs input in the shipped configuration has a value
		withoutPoster = insert("Heat", null, false);
		withPoster = insert("Alien", "/alien.jpg", false);
		insert("Secret", null, true);
	}

	private UUID insert(String title, String poster, boolean hidden) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, status, title, original_title, release_date, description,"
				+ " runtime_minutes, poster_path, hidden) values (?, 'MOVIE', 'WATCHED', ?, ?, '1995-12-15', 'd', 120, ?, ?)",
				id, title, title, poster, hidden);
		return id;
	}

	private static List<UUID> ids(TaskInbox inbox) {
		return inbox.tasks().getContent().stream().map(t -> t.entry().entry().getId()).toList();
	}

	@Test
	void flippingNeedsInputInTheCodeGivesExistingEmptyEntriesATask() {
		assertThat(metadata.find("posterPath", false).orElseThrow().createsTask()).isTrue();

		TaskInbox normal = tasks.inbox(SessionContext.NORMAL, null, 0, 50);
		assertThat(ids(normal)).containsExactly(withoutPoster);
		assertThat(normal.tasks().getContent().getFirst().missingFields()).containsExactly("posterPath");
		assertThat(normal.fields()).containsExactly(new TaskInbox.FieldCount("posterPath", 1));
		// the hidden entry has its task only in full mode
		assertThat(tasks.inbox(SessionContext.FULL, "posterPath", 0, 50).fields())
			.containsExactly(new TaskInbox.FieldCount("posterPath", 2));
		assertThat(ids(tasks.inbox(SessionContext.FULL, "posterPath", 0, 50))).doesNotContain(withPoster);
	}

	@Test
	void theShippedConfigurationGivesTheSameEntriesNoTask() {
		FieldMetadataService shipped = new FieldMetadataService();
		assertThat(shipped.find("posterPath", false).orElseThrow().createsTask()).isFalse();
		TaskService asShipped = new TaskService(shipped, fieldStates, entryRepository, entries);

		for (SessionContext ctx : List.of(SessionContext.NORMAL, SessionContext.FULL)) {
			TaskInbox inbox = asShipped.inbox(ctx, null, 0, 50);
			assertThat(inbox.tasks().getTotalElements()).isZero();
			assertThat(inbox.fields()).isEmpty();
			assertThatThrownBy(() -> asShipped.inbox(ctx, "posterPath", 0, 50))
				.isInstanceOf(FieldValidationException.class);
		}
	}

	/** The field configuration with {@code posterPath} switched to "should have a value"; nothing else differs. */
	@TestConfiguration(proxyBeanMethods = false)
	static class PosterNeedsInput {

		@Bean
		@Primary
		FieldMetadataService posterNeedsInput() {
			return new FieldMetadataService() {

				@Override
				public List<FieldMetadata> fields(boolean fullAccess) {
					return super.fields(fullAccess).stream().map(PosterNeedsInput::flip).toList();
				}

				@Override
				public List<FieldMetadata> fieldsFor(EntryType type, boolean fullAccess) {
					return super.fieldsFor(type, fullAccess).stream().map(PosterNeedsInput::flip).toList();
				}

				@Override
				public Optional<FieldMetadata> find(String key, boolean fullAccess) {
					return super.find(key, fullAccess).map(PosterNeedsInput::flip);
				}
			};
		}

		private static FieldMetadata flip(FieldMetadata f) {
			if (!f.key().equals("posterPath")) {
				return f;
			}
			return new FieldMetadata(f.key(), f.label(), f.type(), f.valueType(), f.kind(), f.appliesTo(), f.searchable(),
					f.required(), f.fullAccessOnly(), f.min(), f.max(), f.enumValues(), true, f.path());
		}

	}

}
