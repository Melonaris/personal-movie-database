package com.pmdb.fields;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.exception.FieldMappingException;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.FieldDefinition;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.field.AppliesTo;
import com.pmdb.model.field.EntryField;
import com.pmdb.model.field.FieldType;
import com.pmdb.model.field.Operator;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** FieldRegistry without Spring: scanning, operators, mode filtering and the startup check logic. */
class FieldRegistryTest {

	/** The rows V1__init.sql inserts. */
	static List<FieldDefinition> v1Rows() {
		return new ArrayList<>(List.of(row("type", AppliesTo.ALL, true), row("status", AppliesTo.ALL, true),
				row("title", AppliesTo.ALL, true), row("originalTitle", AppliesTo.ALL, true),
				row("releaseDate", AppliesTo.ALL, true), row("description", AppliesTo.ALL, true),
				row("posterPath", AppliesTo.ALL, false), row("tmdbId", AppliesTo.ALL, false),
				row("runtimeMinutes", AppliesTo.MOVIE, true), row("seriesStatus", AppliesTo.SERIES, true),
				row("hidden", AppliesTo.ALL, false), row("genre", AppliesTo.ALL, false),
				row("tag", AppliesTo.ALL, false)));
	}

	static FieldDefinition row(String key, AppliesTo appliesTo, boolean needsInput) {
		return new FieldDefinition(key, appliesTo, needsInput, 1);
	}

	private final FieldRegistry registry = new FieldRegistry(Entry.class, v1Rows());

	@Test
	void registersColumnJoinAndComputedFields() {
		assertThat(registry.fields(true)).extracting(RegisteredField::key).containsExactly("type", "status", "title",
				"originalTitle", "releaseDate", "description", "posterPath", "tmdbId", "runtimeMinutes",
				"seriesStatus", "hidden", "genre", "tag", "lastWatched", "seasonCount", "totalEpisodes",
				"watchthroughStatus");
		RegisteredField releaseDate = registry.find("releaseDate", false).orElseThrow();
		assertThat(releaseDate.type()).isEqualTo(FieldType.DATE);
		assertThat(releaseDate.kind()).isEqualTo(RegisteredField.Kind.COLUMN);
		assertThat(releaseDate.path()).isEqualTo("releaseDate");
		assertThat(registry.find("tag", false).orElseThrow().path()).isEqualTo("tags.name");
		assertThat(registry.find("status", false).orElseThrow().enumValues()).containsExactly("WANT_TO_WATCH",
				"WATCHED");
		RegisteredField runtime = registry.find("runtimeMinutes", false).orElseThrow();
		assertThat(runtime.min()).isEqualTo(1L);
		assertThat(runtime.max()).isNull();
	}

	@Test
	void needsInputComesFromFieldDefinition() {
		assertThat(registry.find("status", false).orElseThrow().needsInput()).isTrue();
		assertThat(registry.find("posterPath", false).orElseThrow().needsInput()).isFalse();
		assertThat(registry.find("tag", false).orElseThrow().needsInput()).isFalse();
		assertThat(registry.find("lastWatched", false).orElseThrow().needsInput()).isFalse();
	}

	@Test
	void operatorsFollowTypeAndState() {
		assertThat(registry.find("releaseDate", false).orElseThrow().operators()).containsExactly(Operator.EQ,
				Operator.NEQ, Operator.LT, Operator.LTE, Operator.GT, Operator.GTE, Operator.BETWEEN,
				Operator.HAS_VALUE, Operator.IS_UNKNOWN, Operator.IS_MISSING);
		assertThat(registry.find("title", false).orElseThrow().operators()).containsExactly(Operator.EQ, Operator.NEQ,
				Operator.CONTAINS, Operator.IN);
		assertThat(registry.find("genre", false).orElseThrow().operators()).containsExactly(Operator.EQ, Operator.NEQ,
				Operator.IN, Operator.HAS_VALUE, Operator.IS_MISSING);
		RegisteredField lastWatched = registry.find("lastWatched", false).orElseThrow();
		assertThat(lastWatched.type()).isEqualTo(FieldType.COMPUTED);
		assertThat(lastWatched.valueType()).isEqualTo(FieldType.DATE);
		assertThat(lastWatched.operators()).contains(Operator.GTE, Operator.HAS_VALUE)
				.doesNotContain(Operator.IS_UNKNOWN, Operator.IS_MISSING);
		assertThat(registry.find("posterPath", false).orElseThrow().operators()).isEmpty();
		assertThat(registry.find("watchthroughStatus", false).orElseThrow().enumValues()).containsExactly(
				"IN_PROGRESS", "FINISHED", "ABANDONED");
	}

	@Test
	void onlyNullableColumnsSupportUnknown() {
		assertThat(registry.find("releaseDate", false).orElseThrow().supportsUnknown()).isTrue();
		assertThat(registry.find("title", false).orElseThrow().supportsUnknown()).isFalse();
		assertThat(registry.find("tag", false).orElseThrow().supportsUnknown()).isFalse();
		assertThat(registry.find("seasonCount", false).orElseThrow().supportsUnknown()).isFalse();
	}

	@Test
	void hiddenFieldOnlyExistsInFullMode() {
		assertThat(registry.fields(false)).extracting(RegisteredField::key).doesNotContain("hidden");
		assertThat(registry.find("hidden", false)).isEmpty();
		assertThat(registry.find("hidden", false)).isEqualTo(registry.find("noSuchField", false));
		assertThat(registry.find("hidden", true)).isPresent();
		assertThat(registry.fieldsFor(EntryType.MOVIE, false)).extracting(RegisteredField::key)
				.doesNotContain("hidden");
	}

	@Test
	void fieldsForTypeOnlyListApplicableFields() {
		List<String> movie = registry.fieldsFor(EntryType.MOVIE, false).stream().map(RegisteredField::key).toList();
		List<String> series = registry.fieldsFor(EntryType.SERIES, false).stream().map(RegisteredField::key).toList();
		assertThat(movie).contains("runtimeMinutes", "lastWatched", "title")
				.doesNotContain("seriesStatus", "seasonCount", "totalEpisodes", "watchthroughStatus");
		assertThat(series).contains("seriesStatus", "seasonCount", "totalEpisodes", "watchthroughStatus", "title")
				.doesNotContain("runtimeMinutes", "lastWatched");
	}

	// --- startup check -----------------------------------------------------------------------------------------

	@Test
	void missingRowFailsStartup() {
		List<FieldDefinition> rows = v1Rows();
		rows.removeIf(r -> r.getFieldKey().equals("releaseDate"));
		assertThatThrownBy(() -> new FieldRegistry(Entry.class, rows)).isInstanceOf(FieldMappingException.class)
				.hasMessageContaining("'releaseDate' is declared in code but has no field_definition row");
	}

	@Test
	void rowWithoutAnnotationFailsStartup() {
		List<FieldDefinition> rows = v1Rows();
		rows.add(row("rating", AppliesTo.ALL, true));
		assertThatThrownBy(() -> new FieldRegistry(Entry.class, rows)).isInstanceOf(FieldMappingException.class)
				.hasMessageContaining("'rating' has a field_definition row but no field in code");
	}

	@Test
	void missingRowForJoinFieldFailsStartup() {
		List<FieldDefinition> rows = v1Rows();
		rows.removeIf(r -> r.getFieldKey().equals("tag"));
		assertThatThrownBy(() -> new FieldRegistry(Entry.class, rows))
				.hasMessageContaining("'tag' is declared in code but has no field_definition row");
	}

	@Test
	void appliesToMismatchFailsStartup() {
		List<FieldDefinition> rows = v1Rows();
		rows.removeIf(r -> r.getFieldKey().equals("runtimeMinutes"));
		rows.add(row("runtimeMinutes", AppliesTo.SERIES, true));
		assertThatThrownBy(() -> new FieldRegistry(Entry.class, rows))
				.hasMessageContaining("'runtimeMinutes' applies to MOVIE in code but to SERIES in field_definition");
	}

	@Test
	void rowForComputedFieldFailsStartup() {
		List<FieldDefinition> rows = v1Rows();
		rows.add(row("lastWatched", AppliesTo.MOVIE, false));
		assertThatThrownBy(() -> new FieldRegistry(Entry.class, rows))
				.hasMessageContaining("'lastWatched' is a computed field but has a field_definition row");
	}

	@Test
	void newFieldWithAnnotationAndRowIsAccepted() {
		List<FieldDefinition> rows = v1Rows();
		rows.add(new FieldDefinition("rating", AppliesTo.ALL, true, 2));
		FieldRegistry withRating = new FieldRegistry(EntryWithRating.class, rows);
		RegisteredField rating = withRating.find("rating", false).orElseThrow();
		assertThat(rating.needsInput()).isTrue();
		assertThat(rating.min()).isEqualTo(1L);
		assertThat(rating.max()).isEqualTo(10L);
	}

	@Test
	void invalidAnnotationsFailStartup() {
		assertThatThrownBy(() -> FieldRegistry.scan(BrokenAnnotations.class)).isInstanceOf(FieldMappingException.class)
				.hasMessageContaining("type NUMBER does not fit the Java type String")
				.hasMessageContaining("min / max only apply to NUMBER and DURATION")
				.hasMessageContaining("type MULTI cannot be declared with @EntryField")
				.hasMessageContaining("a primitive field can never be null");
	}

	@Test
	void duplicateKeyFailsStartup() {
		assertThatThrownBy(() -> new FieldRegistry(DuplicateKey.class, List.of(row("title", AppliesTo.ALL, true),
				row("genre", AppliesTo.ALL, false), row("tag", AppliesTo.ALL, false))))
				.hasMessageContaining("'title' is declared twice");
	}

	// --- test entities -----------------------------------------------------------------------------------------

	@SuppressWarnings("unused")
	static class EntryWithRating {

		@EntryField(key = "type", label = "Type", type = FieldType.ENUM, required = true)
		private EntryType type;

		@EntryField(key = "status", label = "Status", type = FieldType.ENUM)
		private com.pmdb.model.enums.EntryStatus status;

		@EntryField(key = "title", label = "Title", type = FieldType.TEXT, required = true)
		private String title;

		@EntryField(key = "originalTitle", label = "Original title", type = FieldType.TEXT)
		private String originalTitle;

		@EntryField(key = "releaseDate", label = "Release date", type = FieldType.DATE)
		private LocalDate releaseDate;

		@EntryField(key = "description", label = "Description", type = FieldType.LONG_TEXT)
		private String description;

		@EntryField(key = "posterPath", label = "Poster", type = FieldType.TEXT, searchable = false)
		private String posterPath;

		@EntryField(key = "tmdbId", label = "TMDB id", type = FieldType.NUMBER, min = 1)
		private Integer tmdbId;

		@EntryField(key = "runtimeMinutes", label = "Runtime", type = FieldType.DURATION, appliesTo = AppliesTo.MOVIE)
		private Integer runtimeMinutes;

		@EntryField(key = "seriesStatus", label = "Airing status", type = FieldType.ENUM, appliesTo = AppliesTo.SERIES)
		private com.pmdb.model.enums.SeriesStatus seriesStatus;

		@EntryField(key = "hidden", label = "Hidden", type = FieldType.BOOLEAN, required = true, fullAccessOnly = true)
		private boolean hidden;

		@EntryField(key = "rating", label = "Rating", type = FieldType.NUMBER, min = 1, max = 10)
		private Integer rating;

	}

	@SuppressWarnings("unused")
	static class BrokenAnnotations {

		@EntryField(key = "a", label = "A", type = FieldType.NUMBER)
		private String wrongJavaType;

		@EntryField(key = "b", label = "B", type = FieldType.TEXT, max = 5)
		private String boundsOnText;

		@EntryField(key = "c", label = "C", type = FieldType.MULTI)
		private String multiOnColumn;

		@EntryField(key = "d", label = "D", type = FieldType.NUMBER)
		private int primitiveNotRequired;

	}

	@SuppressWarnings("unused")
	static class DuplicateKey {

		@EntryField(key = "title", label = "Title", type = FieldType.TEXT, required = true)
		private String title;

		@EntryField(key = "title", label = "Title again", type = FieldType.TEXT)
		private String title2;

	}

}
