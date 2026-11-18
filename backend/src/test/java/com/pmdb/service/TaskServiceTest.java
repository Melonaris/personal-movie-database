package com.pmdb.service;

import static com.pmdb.service.Inputs.input;
import static com.pmdb.service.Inputs.movie;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.SessionContext;
import com.pmdb.model.Task;
import com.pmdb.model.TaskInbox;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.LabelKind;
import com.pmdb.model.field.FieldMetadata;
import com.pmdb.model.field.FieldState;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.spec.EntrySpecs;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** The computed tasks against a real database. Every test rolls back. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class TaskServiceTest {

	static final SessionContext NORMAL = SessionContext.NORMAL;

	static final SessionContext FULL = SessionContext.FULL;

	@Autowired
	TaskService tasks;

	@Autowired
	EntryService entries;

	@Autowired
	TrashService trash;

	@Autowired
	LabelService labels;

	@Autowired
	FieldMetadataService metadata;

	@Autowired
	EntryRepository entryRepository;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void empty() {
		jdbc.update("delete from entry"); // rolled back with the test
	}

	private UUID create(SessionContext ctx, Inputs input) {
		return entries.create(ctx, input.build()).entry().getId();
	}

	/** A series with every field that needs input answered. */
	private static Inputs series(String title) {
		return input().set("type", EntryType.SERIES)
			.set("title", title)
			.set("status", EntryStatus.WANT_TO_WATCH)
			.unknown("originalTitle")
			.unknown("releaseDate")
			.unknown("description")
			.unknown("seriesStatus")
			.unknown("rating");
	}

	private void clear(UUID id, String... keys) {
		Inputs in = input();
		for (String k : keys) {
			in.set(k, null);
		}
		entries.update(FULL, id, in.build());
	}

	private TaskInbox inbox(SessionContext ctx) {
		return tasks.inbox(ctx, null, 0, 50);
	}

	private static List<String> titles(TaskInbox inbox) {
		return inbox.tasks().getContent().stream().map(t -> t.entry().entry().getTitle()).toList();
	}

	@Test
	void aNewEntryHasNoTask() {
		create(NORMAL, movie("Heat"));
		assertThat(inbox(NORMAL).tasks().getTotalElements()).isZero();
		assertThat(inbox(NORMAL).fields()).isEmpty();
	}

	@Test
	void anEntryWithMissingFieldsIsOneTaskListingAllOfThem() {
		UUID heat = create(NORMAL, movie("Heat"));
		clear(heat, "description", "runtimeMinutes", "status");

		TaskInbox inbox = inbox(NORMAL);
		assertThat(inbox.tasks().getTotalElements()).isEqualTo(1);
		Task task = inbox.tasks().getContent().getFirst();
		assertThat(task.entry().entry().getId()).isEqualTo(heat);
		assertThat(task.missingFields()).containsExactly("status", "description", "runtimeMinutes");
		assertThat(inbox.fields()).containsExactly(new TaskInbox.FieldCount("status", 1),
				new TaskInbox.FieldCount("description", 1), new TaskInbox.FieldCount("runtimeMinutes", 1));
	}

	@Test
	void countsArePerFieldAndTasksAreSortedByTitle() {
		UUID b = create(NORMAL, movie("b movie"));
		UUID a = create(NORMAL, movie("A movie"));
		UUID s = create(NORMAL, series("Series"));
		create(NORMAL, movie("Complete"));
		clear(a, "description");
		clear(b, "description", "releaseDate");
		clear(s, "seriesStatus");

		TaskInbox inbox = inbox(NORMAL);
		assertThat(titles(inbox)).containsExactly("A movie", "b movie", "Series");
		assertThat(inbox.fields()).containsExactly(new TaskInbox.FieldCount("releaseDate", 1),
				new TaskInbox.FieldCount("description", 2), new TaskInbox.FieldCount("seriesStatus", 1));
		// filtered by a field: only entries missing it, each still listing all its missing fields
		TaskInbox description = tasks.inbox(NORMAL, "description", 0, 50);
		assertThat(titles(description)).containsExactly("A movie", "b movie");
		assertThat(description.tasks().getContent().get(1).missingFields()).containsExactly("releaseDate",
				"description");
		assertThat(description.fields()).isEqualTo(inbox.fields());
		// paging
		TaskInbox second = tasks.inbox(NORMAL, null, 1, 1);
		assertThat(titles(second)).containsExactly("b movie");
		assertThat(second.tasks().getTotalElements()).isEqualTo(3);
	}

	@Test
	void aFieldThatDoesNotApplyOrNeedsNoInputNeverCreatesATask() {
		UUID s = create(NORMAL, series("Series"));
		UUID m = create(NORMAL, movie("Movie"));
		// runtimeMinutes doesn't apply to series: it is never missing there
		assertThat(entries.get(NORMAL, s).fieldStates()).doesNotContainKey("runtimeMinutes");
		// poster, TMDB id, tags and genres need no input: empty is normal
		assertThat(entries.get(NORMAL, m).fieldStates()).containsEntry("posterPath", FieldState.MISSING)
			.containsEntry("tag", FieldState.MISSING);
		assertThat(inbox(NORMAL).tasks().getTotalElements()).isZero();
		assertThat(tasks.inbox(NORMAL, "runtimeMinutes", 0, 50).tasks().getTotalElements()).isZero();
	}

	@Test
	void aNullStatusWithoutMarkerIsATask() {
		UUID id = create(NORMAL, movie("Heat"));
		clear(id, "status");
		assertThat(tasks.inbox(NORMAL, "status", 0, 50).tasks().getTotalElements()).isEqualTo(1);
	}

	@Test
	void answeringSomeFieldsShrinksTheTaskAndAnsweringAllRemovesIt() {
		UUID id = create(NORMAL, movie("Heat"));
		clear(id, "description", "releaseDate");

		Task left = tasks.complete(NORMAL, id, input().set("description", "A heist").build());
		assertThat(left.missingFields()).containsExactly("releaseDate");
		assertThat(inbox(NORMAL).tasks().getContent().getFirst().missingFields()).containsExactly("releaseDate");

		Task done = tasks.complete(NORMAL, id, input().unknown("releaseDate").build());
		assertThat(done.missingFields()).isEmpty();
		assertThat(inbox(NORMAL).tasks().getTotalElements()).isZero();
		assertThat(inbox(NORMAL).fields()).isEmpty();
	}

	@Test
	void trashedEntriesHaveNoTasks() {
		UUID id = create(NORMAL, movie("Heat"));
		clear(id, "description");
		trash.moveToTrash(NORMAL, id);
		assertThat(inbox(NORMAL).tasks().getTotalElements()).isZero();
		assertThat(inbox(FULL).tasks().getTotalElements()).isZero();
		assertThat(inbox(NORMAL).fields()).isEmpty();
	}

	@Test
	void hiddenEntriesHaveNoTasksAndAreNotCountedInNormalMode() {
		UUID secret = create(FULL, movie("Secret").hidden(true));
		UUID plain = create(NORMAL, movie("Plain"));
		clear(secret, "description", "releaseDate");
		clear(plain, "description");

		TaskInbox normal = inbox(NORMAL);
		assertThat(titles(normal)).containsExactly("Plain");
		assertThat(normal.tasks().getTotalElements()).isEqualTo(1);
		assertThat(normal.fields()).containsExactly(new TaskInbox.FieldCount("description", 1));
		assertThat(titles(tasks.inbox(NORMAL, "releaseDate", 0, 50))).isEmpty();
		assertThatThrownBy(() -> tasks.complete(NORMAL, secret, input().set("description", "x").build()))
			.isInstanceOf(NotFoundException.class);

		TaskInbox full = inbox(FULL);
		assertThat(titles(full)).containsExactly("Plain", "Secret");
		assertThat(full.fields()).containsExactly(new TaskInbox.FieldCount("releaseDate", 1),
				new TaskInbox.FieldCount("description", 2));
	}

	@Test
	void aFieldFilterWithoutTasksIsRejectedAndHiddenLooksLikeANonexistentField() {
		for (String key : List.of("nope", "hidden", "posterPath", "tag", "lastWatched", "title")) {
			assertThatThrownBy(() -> tasks.inbox(NORMAL, key, 0, 50)).as(key)
				.isInstanceOfSatisfying(FieldValidationException.class,
						e -> assertThat(e.errors()).containsExactly(Map.entry("field",
								TaskService.NO_TASK_FIELD)));
		}
	}

	/**
	 * Tags and genres need no input today, but the task query also covers a label field that would: MISSING means "no
	 * label the session may see", so an entry whose only tag is hidden misses it in normal mode, exactly like one
	 * without tags (the field-state rule for labels).
	 */
	@Test
	void aLabelFieldIsMissingWhenTheSessionSeesNoLabel() {
		UUID tagged = create(FULL, movie("Tagged").set("tag", List.of("secret")));
		create(FULL, movie("Untagged"));
		entryRepository.flush();
		UUID secretTag = jdbc.queryForObject("select id from tag where name = 'secret'", UUID.class);
		labels.update(FULL, LabelKind.TAG, secretTag, true);
		FieldMetadata tag = metadata.find("tag", false).orElseThrow();

		assertThat(entryRepository.countLive(NORMAL, EntrySpecs.fieldIsMissing(NORMAL, tag))).isEqualTo(2);
		assertThat(entryRepository.countLive(FULL, EntrySpecs.fieldIsMissing(FULL, tag))).isEqualTo(1);
		assertThat(entries.get(NORMAL, tagged).fieldStates()).containsEntry("tag", FieldState.MISSING);
		// a field that applies to series only is never missing on a movie
		FieldMetadata seriesStatus = metadata.find("seriesStatus", false).orElseThrow();
		assertThat(entryRepository.countLive(FULL, EntrySpecs.fieldIsMissing(FULL, seriesStatus))).isZero();
		// no fields, no tasks (not "everything")
		assertThat(entryRepository.countLive(FULL, EntrySpecs.hasOpenTask(FULL, List.of()))).isZero();
	}

}
