package com.pmdb.service;

import static com.pmdb.service.Inputs.input;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.exception.FieldMappingException;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.ComputedValues;
import com.pmdb.model.SessionContext;
import com.pmdb.model.VisibleLabels;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.field.AppliesTo;
import com.pmdb.model.field.FieldKind;
import com.pmdb.model.field.FieldMetadata;
import com.pmdb.model.field.FieldState;
import com.pmdb.model.field.FieldType;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Field states and the consistency rules on typed entities, against the real schema. Every test rolls back. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class FieldStateServiceTest {

	@Autowired
	FieldStateService service;

	@Autowired
	FieldMetadataService metadata;

	@Autowired
	LabelService labels;

	@Autowired
	EntityManager em;

	@Autowired
	JdbcTemplate jdbc;

	// --- states ------------------------------------------------------------------------------------------------

	@Test
	void valueIsKnownNullWithMarkerIsUnknownNullWithoutIsMissing() {
		Entry movie = persistedMovie();
		movie.setReleaseDate(LocalDate.of(1998, 5, 1));
		movie.addUnknownMarker("originalTitle");
		Map<String, FieldState> states = reload(movie);

		assertThat(states.get("releaseDate")).isEqualTo(FieldState.KNOWN);
		assertThat(states.get("originalTitle")).isEqualTo(FieldState.UNKNOWN);
		assertThat(states.get("description")).isEqualTo(FieldState.MISSING);
		assertThat(states.get("title")).isEqualTo(FieldState.KNOWN);
	}

	@Test
	void statesListEveryFieldOfTheModeThatApplies() {
		Entry movie = persistedMovie();
		assertThat(states(movie, false).keySet()).containsExactly("type", "status", "title", "originalTitle",
				"releaseDate", "description", "posterPath", "tmdbId", "runtimeMinutes", "rating", "trailer", "genre",
				"tag", "studio", "composer", "director", "lastWatched");
		assertThat(states(movie, true)).containsEntry("hidden", FieldState.KNOWN);
		Entry series = new Entry(EntryType.SERIES, "Lost");
		em.persist(series);
		assertThat(states(series, false).keySet()).contains("seriesStatus", "seasonCount", "creator", "studio", "network")
			.doesNotContain("runtimeMinutes", "lastWatched", "hidden", "director");
		// step 20: an empty list is MISSING
		assertThat(states(movie, false)).containsEntry("director", FieldState.MISSING);
		assertThat(states(series, false)).containsEntry("creator", FieldState.MISSING);
		// step 21: studios and networks are label fields, MISSING without one
		assertThat(states(movie, false)).containsEntry("studio", FieldState.MISSING).doesNotContainKey("network");
		assertThat(states(series, false)).containsEntry("network", FieldState.MISSING);
	}

	@Test
	void computedFieldsAreKnownOnlyWithAValue() {
		Entry series = new Entry(EntryType.SERIES, "Lost");
		em.persist(series);
		Map<String, FieldState> states = service.states(series, VisibleLabels.NONE,
				new ComputedValues(null, 2, 47, null), false);
		assertThat(states).containsEntry("seasonCount", FieldState.KNOWN)
			.containsEntry("totalEpisodes", FieldState.KNOWN)
			.containsEntry("watchthroughStatus", FieldState.MISSING);
	}

	@Test
	void hiddenTagsAndGenresAreLeftOutInNormalMode() {
		Tag visible = new Tag("comfort watch", false);
		Tag hidden = new Tag("secret", true);
		Genre hiddenGenre = new Genre(99, "Hidden genre");
		hiddenGenre.setHidden(true);
		em.persist(visible);
		em.persist(hidden);
		em.persist(hiddenGenre);
		Entry movie = persistedMovie();
		movie.getTags().add(visible);
		movie.getTags().add(hidden);
		movie.getGenres().add(hiddenGenre);
		em.flush();

		assertThat(labels.visibleTags(SessionContext.NORMAL, movie)).extracting(Tag::getName)
			.containsExactly("comfort watch");
		Map<String, FieldState> normal = states(movie, false);
		assertThat(normal.get("tag")).isEqualTo(FieldState.KNOWN);
		// an entry whose only genre is hidden looks exactly like one without genres
		assertThat(normal.get("genre")).isEqualTo(FieldState.MISSING);
		assertThat(labels.visibleTags(SessionContext.FULL, movie)).extracting(Tag::getName)
			.containsExactly("comfort watch", "secret");
		assertThat(states(movie, true).get("genre")).isEqualTo(FieldState.KNOWN);
	}

	// --- consistency rules -------------------------------------------------------------------------------------

	@Test
	void settingAValueRemovesTheUnknownMarker() {
		Entry movie = persistedMovie();
		apply(movie, input().unknown("releaseDate"));
		em.flush();
		assertThat(markers(movie)).containsExactly("releaseDate");

		apply(movie, input().set("releaseDate", LocalDate.of(1995, 12, 15)));
		em.flush();
		assertThat(markers(movie)).isEmpty();
		assertThat(reload(movie).get("releaseDate")).isEqualTo(FieldState.KNOWN);
	}

	@Test
	void markingUnknownNullsTheValue() {
		Entry movie = persistedMovie();
		apply(movie, input().set("runtimeMinutes", 170));
		em.flush();
		apply(movie, input().unknown("runtimeMinutes"));
		em.flush();
		assertThat(jdbc.queryForObject("select runtime_minutes from entry where id = ?", Integer.class, movie.getId()))
			.isNull();
		assertThat(markers(movie)).containsExactly("runtimeMinutes");
		assertThat(reload(movie).get("runtimeMinutes")).isEqualTo(FieldState.UNKNOWN);
	}

	@Test
	void clearingMakesTheFieldMissingAgain() {
		Entry movie = persistedMovie();
		apply(movie, input().set("description", "A heist."));
		apply(movie, input().set("description", null));
		assertThat(service.columnState(movie, "description")).isEqualTo(FieldState.MISSING);

		apply(movie, input().unknown("originalTitle"));
		apply(movie, input().set("originalTitle", null));
		em.flush();
		assertThat(markers(movie)).isEmpty();
		assertThat(reload(movie).get("originalTitle")).isEqualTo(FieldState.MISSING);
	}

	@Test
	void blankTextClearsAndTextIsTrimmed() {
		Entry movie = persistedMovie();
		apply(movie, input().unknown("originalTitle"));
		apply(movie, input().set("originalTitle", "   "));
		assertThat(service.columnState(movie, "originalTitle")).isEqualTo(FieldState.MISSING);
		apply(movie, input().set("title", "  Heat  ").set("status", EntryStatus.WANT_TO_WATCH));
		assertThat(movie.getTitle()).isEqualTo("Heat");
		assertThat(movie.getStatus()).isEqualTo(EntryStatus.WANT_TO_WATCH);
	}

	@Test
	void fieldsTheInputDoesNotMentionStayAsTheyAre() {
		Entry movie = persistedMovie();
		apply(movie, input().set("description", "A heist.").unknown("releaseDate"));
		apply(movie, input().set("runtimeMinutes", 170));
		assertThat(movie.getDescription()).isEqualTo("A heist.");
		assertThat(movie.getUnknownFields()).containsExactly("releaseDate");
	}

	@Test
	void deletingAnEntryDeletesItsMarkers() {
		Entry movie = persistedMovie();
		apply(movie, input().unknown("releaseDate").unknown("description"));
		em.flush();
		assertThat(markers(movie)).hasSize(2);

		em.remove(movie);
		em.flush();
		assertThat(jdbc.queryForObject("select count(*) from entry_unknown_field where entry_id = ?", Integer.class,
				movie.getId()))
			.isZero();
	}

	@Test
	void permanentDeleteInSqlCascadesToMarkers() {
		Entry movie = persistedMovie();
		apply(movie, input().unknown("releaseDate"));
		em.flush();
		em.clear();
		jdbc.update("delete from entry where id = ?", movie.getId());
		assertThat(jdbc.queryForObject("select count(*) from entry_unknown_field", Integer.class)).isZero();
	}

	@Test
	void missingInputListsTheOpenTaskFields() {
		Entry movie = persistedMovie();
		assertThat(missing(movie)).containsExactly("status", "originalTitle", "releaseDate", "description",
				"runtimeMinutes", "rating");
		apply(movie, input().set("status", EntryStatus.WATCHED)
			.unknown("originalTitle")
			.set("releaseDate", LocalDate.of(1995, 12, 15))
			.unknown("description")
			.unknown("rating"));
		// tags, genres, poster and TMDB id have needs_input = false; seriesStatus doesn't apply to movies
		assertThat(missing(movie)).containsExactly("runtimeMinutes");
	}

	// --- validation --------------------------------------------------------------------------------------------

	@Test
	void invalidValuesAreRejectedAndNothingChanges() {
		Entry movie = persistedMovie();
		assertThatThrownBy(() -> apply(movie, input().set("description", "valid on its own")
			.set("runtimeMinutes", 0)
			.set("tmdbId", -5)))
			.isInstanceOfSatisfying(FieldValidationException.class,
					e -> assertThat(e.errors()).containsOnlyKeys("runtimeMinutes", "tmdbId")
						.containsEntry("runtimeMinutes", "Runtime must be at least 1"));
		assertThat(movie.getDescription()).isNull();
	}

	@Test
	void requiredFieldsCanBeNeitherUnknownNorCleared() {
		Entry movie = persistedMovie();
		assertThatThrownBy(() -> apply(movie, input().unknown("title"))).isInstanceOf(FieldValidationException.class)
			.hasMessageContaining("Title is required");
		assertThatThrownBy(() -> apply(movie, input().set("title", ""))).hasMessageContaining("Title is required");
		assertThatThrownBy(() -> apply(movie, input().set("type", EntryType.SERIES)))
			.hasMessageContaining("cannot be changed");
	}

	@Test
	void aValueAndUnknownAtOnceIsRejected() {
		Entry movie = persistedMovie();
		assertThatThrownBy(() -> apply(movie, input().set("description", "x").unknown("description")))
			.hasMessageContaining("can't have a value and be unknown");
	}

	@Test
	void fieldsThatDontApplyOrAreComputedAreRejected() {
		Entry movie = persistedMovie();
		assertThatThrownBy(() -> apply(movie, input().set("seriesStatus", com.pmdb.model.enums.SeriesStatus.ENDED)))
			.hasMessageContaining("does not apply to MOVIE");
		assertThatThrownBy(() -> apply(movie, input().unknown("seriesStatus")))
			.hasMessageContaining("does not apply to MOVIE");
		assertThatThrownBy(() -> apply(movie, input().unknown("lastWatched"))).hasMessageContaining("read-only");
		assertThatThrownBy(() -> apply(movie, input().unknown("tag"))).hasMessageContaining("can't be unknown");
		assertThatThrownBy(() -> apply(movie, input().set("tag", List.of(" ")))).hasMessageContaining("list of names");
	}

	@Test
	void hiddenFieldIsRejectedInNormalModeExactlyLikeANonexistentField() {
		Entry movie = persistedMovie();
		FieldValidationException hidden = catchValidation(() -> apply(movie, input().unknown("hidden"), false));
		FieldValidationException nonexistent = catchValidation(
				() -> apply(movie, input().unknown("noSuchField"), false));
		assertThat(hidden.errors().get("hidden")).isEqualTo(nonexistent.errors().get("noSuchField"));
		assertThat(movie.isHidden()).isFalse();

		// full mode knows the field, but it always has a value
		assertThatThrownBy(() -> apply(movie, input().unknown("hidden"), true)).hasMessageContaining("required");
		// the generic write path never sets it (EntryService does, for full sessions only)
		apply(movie, input().hidden(true), true);
		assertThat(movie.isHidden()).isFalse();
	}

	@Test
	void everyColumnAndComputedFieldNeedsAnAccessor() {
		List<FieldMetadata> fields = new ArrayList<>(metadata.fields(true));
		FieldStateService.checkTables(fields);
		fields.add(new FieldMetadata("favorite", "Favorite", FieldType.BOOLEAN, FieldType.BOOLEAN, FieldKind.COLUMN,
				AppliesTo.ALL, true, false, false, null, null, List.of(), true, "favorite"));
		assertThatThrownBy(() -> FieldStateService.checkTables(fields)).isInstanceOf(FieldMappingException.class)
			.hasMessageContaining("'favorite' is a column field without an accessor");
		fields.removeIf(f -> f.key().equals("favorite") || f.key().equals("lastWatched"));
		assertThatThrownBy(() -> FieldStateService.checkTables(fields))
			.hasMessageContaining("'lastWatched' has a computed accessor but is no computed field");
	}

	// --- helpers -----------------------------------------------------------------------------------------------

	private void apply(Entry entry, Inputs input) {
		apply(entry, input, false);
	}

	private void apply(Entry entry, Inputs input, boolean fullAccess) {
		Map<String, String> errors = new LinkedHashMap<>();
		Runnable changes = service.prepare(entry, input.build(), fullAccess, false, errors);
		if (!errors.isEmpty()) {
			throw new FieldValidationException(errors);
		}
		changes.run();
	}

	private Map<String, FieldState> states(Entry entry, boolean fullAccess) {
		SessionContext ctx = new SessionContext(fullAccess);
		return service.states(entry, labels.visible(ctx, entry), ComputedValues.NONE, fullAccess);
	}

	private List<String> missing(Entry entry) {
		return service.missingInput(entry.getType(), states(entry, false), false)
			.stream()
			.map(FieldMetadata::key)
			.toList();
	}

	// --- watch tracking: the automatic status change --------------------------------------------------------------

	@Test
	void markWatchedSetsWatchedFromWantToWatchFromNullAndFromUnknownAndRemovesTheMarker() {
		for (EntryStatus before : new EntryStatus[] { EntryStatus.WANT_TO_WATCH, null }) {
			Entry movie = persistedMovie();
			movie.setStatus(before);
			service.markWatched(movie);
			assertThat(reload(movie).get("status")).isEqualTo(FieldState.KNOWN);
			assertThat(em.find(Entry.class, movie.getId()).getStatus()).isEqualTo(EntryStatus.WATCHED);
		}
		Entry unknown = persistedMovie();
		unknown.addUnknownMarker("status");
		em.flush();
		assertThat(markers(unknown)).containsExactly("status");
		service.markWatched(unknown);
		em.flush();
		assertThat(markers(unknown)).isEmpty();
		assertThat(reload(unknown).get("status")).isEqualTo(FieldState.KNOWN);
	}

	@Test
	void markWatchedLeavesAnAlreadyWatchedEntryAlone() {
		Entry movie = persistedMovie();
		movie.setStatus(EntryStatus.WATCHED);
		em.flush();
		java.time.Instant updated = movie.getUpdatedAt();
		service.markWatched(movie);
		assertThat(movie.getUpdatedAt()).isEqualTo(updated);
		assertThat(movie.getStatus()).isEqualTo(EntryStatus.WATCHED);
	}

	private Entry persistedMovie() {
		Entry movie = new Entry(EntryType.MOVIE, "Heat");
		em.persist(movie);
		em.flush();
		return movie;
	}

	private Map<String, FieldState> reload(Entry entry) {
		em.flush();
		em.clear();
		return states(em.find(Entry.class, entry.getId()), false);
	}

	private List<String> markers(Entry entry) {
		return jdbc.queryForList("select field_key from entry_unknown_field where entry_id = ? order by field_key",
				String.class, entry.getId());
	}

	private static FieldValidationException catchValidation(Runnable r) {
		try {
			r.run();
		}
		catch (FieldValidationException e) {
			return e;
		}
		throw new AssertionError("expected a FieldValidationException");
	}

}
