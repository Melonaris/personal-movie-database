package com.pmdb.fields;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Field states and the consistency rules, against the real schema. Every test rolls back. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class FieldStateServiceTest {

	@Autowired
	FieldStateService service;

	@Autowired
	FieldRegistry registry;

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
		Map<String, FieldValue> fields = reload(movie);

		assertThat(fields.get("releaseDate")).isEqualTo(FieldValue.known(LocalDate.of(1998, 5, 1)));
		assertThat(fields.get("originalTitle")).isEqualTo(FieldValue.UNKNOWN);
		assertThat(fields.get("description")).isEqualTo(FieldValue.MISSING);
		assertThat(fields.get("title")).isEqualTo(FieldValue.known("Heat"));
	}

	@Test
	void readAllListsOnlyStoredFieldsThatApply() {
		Entry movie = persistedMovie();
		assertThat(service.readAll(movie, false).keySet()).containsExactly("type", "status", "title",
				"originalTitle", "releaseDate", "description", "posterPath", "tmdbId", "runtimeMinutes", "genre",
				"tag");
		assertThat(service.readAll(movie, true).keySet()).contains("hidden");
		Entry series = new Entry(EntryType.SERIES, "Lost");
		em.persist(series);
		assertThat(service.readAll(series, false).keySet()).contains("seriesStatus").doesNotContain("runtimeMinutes",
				"seasonCount", "hidden");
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

		Map<String, FieldValue> normal = service.readAll(movie, false);
		assertThat(normal.get("tag")).isEqualTo(FieldValue.known(List.of("comfort watch")));
		// an entry whose only genre is hidden looks exactly like one without genres
		assertThat(normal.get("genre")).isEqualTo(FieldValue.MISSING);
		Map<String, FieldValue> full = service.readAll(movie, true);
		assertThat(full.get("tag")).isEqualTo(FieldValue.known(List.of("comfort watch", "secret")));
		assertThat(full.get("genre")).isEqualTo(FieldValue.known(List.of("Hidden genre")));
	}

	// --- consistency rules -------------------------------------------------------------------------------------

	@Test
	void settingAValueRemovesTheUnknownMarker() {
		Entry movie = persistedMovie();
		service.apply(movie, "releaseDate", FieldValue.UNKNOWN, false);
		em.flush();
		assertThat(markers(movie)).containsExactly("releaseDate");

		service.apply(movie, "releaseDate", FieldValue.known("1995-12-15"), false);
		em.flush();
		assertThat(markers(movie)).isEmpty();
		assertThat(reload(movie).get("releaseDate")).isEqualTo(FieldValue.known(LocalDate.of(1995, 12, 15)));
	}

	@Test
	void markingUnknownNullsTheValue() {
		Entry movie = persistedMovie();
		service.apply(movie, "runtimeMinutes", FieldValue.known(170), false);
		em.flush();
		service.apply(movie, "runtimeMinutes", FieldValue.UNKNOWN, false);
		em.flush();
		assertThat(jdbc.queryForObject("select runtime_minutes from entry where id = ?", Integer.class, movie.getId()))
				.isNull();
		assertThat(markers(movie)).containsExactly("runtimeMinutes");
		assertThat(reload(movie).get("runtimeMinutes")).isEqualTo(FieldValue.UNKNOWN);
	}

	@Test
	void clearingMakesTheFieldMissingAgain() {
		Entry movie = persistedMovie();
		service.apply(movie, "description", FieldValue.known("A heist."), false);
		service.apply(movie, "description", FieldValue.MISSING, false);
		assertThat(service.read(movie, field("description"), false)).isEqualTo(FieldValue.MISSING);

		service.apply(movie, "originalTitle", FieldValue.UNKNOWN, false);
		service.apply(movie, "originalTitle", FieldValue.MISSING, false);
		em.flush();
		assertThat(markers(movie)).isEmpty();
		assertThat(reload(movie).get("originalTitle")).isEqualTo(FieldValue.MISSING);
	}

	@Test
	void knownWithBlankValueClears() {
		Entry movie = persistedMovie();
		service.apply(movie, "originalTitle", FieldValue.UNKNOWN, false);
		service.apply(movie, "originalTitle", FieldValue.known("   "), false);
		assertThat(service.read(movie, field("originalTitle"), false)).isEqualTo(FieldValue.MISSING);
	}

	@Test
	void deletingAnEntryDeletesItsMarkers() {
		Entry movie = persistedMovie();
		service.apply(movie, "releaseDate", FieldValue.UNKNOWN, false);
		service.apply(movie, "description", FieldValue.UNKNOWN, false);
		em.flush();
		assertThat(markers(movie)).hasSize(2);

		em.remove(movie);
		em.flush();
		assertThat(jdbc.queryForObject("select count(*) from entry_unknown_field where entry_id = ?", Integer.class,
				movie.getId())).isZero();
	}

	@Test
	void permanentDeleteInSqlCascadesToMarkers() {
		Entry movie = persistedMovie();
		service.apply(movie, "releaseDate", FieldValue.UNKNOWN, false);
		em.flush();
		em.clear();
		jdbc.update("delete from entry where id = ?", movie.getId());
		assertThat(jdbc.queryForObject("select count(*) from entry_unknown_field", Integer.class)).isZero();
	}

	@Test
	void missingInputListsTheOpenTaskFields() {
		Entry movie = persistedMovie();
		assertThat(service.missingInput(movie, false)).extracting(RegisteredField::key).containsExactly("status",
				"originalTitle", "releaseDate", "description", "runtimeMinutes");
		service.applyAll(movie, Map.of("status", FieldValue.known("WATCHED"), "originalTitle", FieldValue.UNKNOWN,
				"releaseDate", FieldValue.known("1995-12-15"), "description", FieldValue.UNKNOWN), false);
		// tags, genres, poster and TMDB id have needs_input = false; seriesStatus doesn't apply to movies
		assertThat(service.missingInput(movie, false)).extracting(RegisteredField::key)
				.containsExactly("runtimeMinutes");
	}

	// --- validation --------------------------------------------------------------------------------------------

	@Test
	void valuesAreConvertedToTheFieldType() {
		Entry movie = persistedMovie();
		service.applyAll(movie, Map.of("status", FieldValue.known("WANT_TO_WATCH"), "runtimeMinutes",
				FieldValue.known(170L), "tmdbId", FieldValue.known("949"), "title", FieldValue.known("  Heat  ")),
				false);
		assertThat(movie.getStatus()).isEqualTo(EntryStatus.WANT_TO_WATCH);
		assertThat(movie.getRuntimeMinutes()).isEqualTo(170);
		assertThat(movie.getTmdbId()).isEqualTo(949);
		assertThat(movie.getTitle()).isEqualTo("Heat");
	}

	@Test
	void invalidValuesAreRejectedAndNothingChanges() {
		Entry movie = persistedMovie();
		Map<String, FieldValue> inputs = new LinkedHashMap<>();
		inputs.put("description", FieldValue.known("valid on its own"));
		inputs.put("runtimeMinutes", FieldValue.known(0));
		inputs.put("releaseDate", FieldValue.known("15.12.1995"));
		inputs.put("status", FieldValue.known("WATCHING"));
		inputs.put("tmdbId", FieldValue.known(1.5));
		assertThatThrownBy(() -> service.applyAll(movie, inputs, false)).isInstanceOfSatisfying(
				FieldValidationException.class,
				e -> assertThat(e.errors()).containsOnlyKeys("runtimeMinutes", "releaseDate", "status", "tmdbId")
						.containsEntry("runtimeMinutes", "Runtime must be at least 1"));
		assertThat(movie.getDescription()).isNull();
	}

	@Test
	void requiredFieldsCanBeNeitherUnknownNorCleared() {
		Entry movie = persistedMovie();
		assertThatThrownBy(() -> service.apply(movie, "title", FieldValue.UNKNOWN, false))
				.isInstanceOf(FieldValidationException.class).hasMessageContaining("Title is required");
		assertThatThrownBy(() -> service.apply(movie, "title", FieldValue.known(""), false))
				.hasMessageContaining("Title is required");
		assertThatThrownBy(() -> service.apply(movie, "type", FieldValue.known("SERIES"), false))
				.hasMessageContaining("cannot be changed");
	}

	@Test
	void fieldsThatDontApplyOrAreComputedAreRejected() {
		Entry movie = persistedMovie();
		assertThatThrownBy(() -> service.apply(movie, "seriesStatus", FieldValue.known("ENDED"), false))
				.hasMessageContaining("does not apply to MOVIE");
		assertThatThrownBy(() -> service.apply(movie, "seriesStatus", FieldValue.UNKNOWN, false))
				.hasMessageContaining("does not apply to MOVIE");
		assertThatThrownBy(() -> service.apply(movie, "lastWatched", FieldValue.known("2024-01-01"), false))
				.hasMessageContaining("read-only");
		assertThatThrownBy(() -> service.apply(movie, "title", null, false)).hasMessageContaining("state");
	}

	@Test
	void hiddenFieldIsRejectedInNormalModeExactlyLikeANonexistentField() {
		Entry movie = persistedMovie();
		FieldValidationException hidden = catchValidation(
				() -> service.apply(movie, "hidden", FieldValue.known(true), false));
		FieldValidationException nonexistent = catchValidation(
				() -> service.apply(movie, "noSuchField", FieldValue.known(true), false));
		assertThat(hidden.errors().get("hidden")).isEqualTo(nonexistent.errors().get("noSuchField"));
		assertThat(movie.isHidden()).isFalse();

		service.apply(movie, "hidden", FieldValue.known(true), true);
		assertThat(movie.isHidden()).isTrue();
		assertThatThrownBy(() -> service.apply(movie, "hidden", FieldValue.UNKNOWN, true))
				.hasMessageContaining("required");
	}

	// --- helpers -----------------------------------------------------------------------------------------------

	private Entry persistedMovie() {
		Entry movie = new Entry(EntryType.MOVIE, "Heat");
		em.persist(movie);
		em.flush();
		return movie;
	}

	private Map<String, FieldValue> reload(Entry entry) {
		em.flush();
		em.clear();
		return service.readAll(em.find(Entry.class, entry.getId()), false);
	}

	private List<String> markers(Entry entry) {
		return jdbc.queryForList("select field_key from entry_unknown_field where entry_id = ? order by field_key",
				String.class, entry.getId());
	}

	private RegisteredField field(String key) {
		return registry.find(key, true).orElseThrow();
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
