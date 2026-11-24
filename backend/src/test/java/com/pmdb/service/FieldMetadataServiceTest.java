package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.exception.FieldMappingException;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.FieldDefinition;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.field.AppliesTo;
import com.pmdb.model.field.EntryField;
import com.pmdb.model.field.FieldKind;
import com.pmdb.model.field.FieldMetadata;
import com.pmdb.model.field.FieldType;
import com.pmdb.model.field.Operator;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** FieldMetadataService without Spring: scanning, operators, mode filtering and the startup check logic. */
class FieldMetadataServiceTest {

	/** The rows the migrations insert (V1__init.sql, V3__add_rating.sql, V6__composer.sql). */
	static List<FieldDefinition> migrationRows() {
		return new ArrayList<>(List.of(row("type", AppliesTo.ALL, true), row("status", AppliesTo.ALL, true),
				row("title", AppliesTo.ALL, true), row("originalTitle", AppliesTo.ALL, true),
				row("releaseDate", AppliesTo.ALL, true), row("description", AppliesTo.ALL, true),
				row("posterPath", AppliesTo.ALL, false), row("tmdbId", AppliesTo.ALL, false),
				row("runtimeMinutes", AppliesTo.MOVIE, true), row("seriesStatus", AppliesTo.SERIES, true),
				row("rating", AppliesTo.ALL, true), row("trailer", AppliesTo.ALL, false),
				row("hidden", AppliesTo.ALL, false), row("genre", AppliesTo.ALL, false),
				row("tag", AppliesTo.ALL, false), row("studio", AppliesTo.ALL, false),
				row("network", AppliesTo.SERIES, false), row("composer", AppliesTo.ALL, false),
				row("director", AppliesTo.MOVIE, false), row("creator", AppliesTo.SERIES, false)));
	}

	static FieldDefinition row(String key, AppliesTo appliesTo, boolean needsInput) {
		return new FieldDefinition(key, appliesTo, needsInput, 1);
	}

	private final FieldMetadataService registry = new FieldMetadataService(Entry.class, migrationRows());

	@Test
	void registersColumnJoinAndComputedFields() {
		assertThat(registry.fields(true)).extracting(FieldMetadata::key).containsExactly("type", "status", "title",
				"originalTitle", "releaseDate", "description", "posterPath", "tmdbId", "runtimeMinutes",
				"seriesStatus", "rating", "trailer", "hidden", "genre", "tag", "studio", "network", "composer", "director", "creator", "actor",
				"lastWatched", "seasonCount", "totalEpisodes", "watchthroughStatus");
		// step 13, D2: the search-only actor field: searchable, no value, no state, no task, not sortable
		FieldMetadata actor = registry.find("actor", false).orElseThrow();
		assertThat(actor.searchOnly()).isTrue();
		assertThat(actor.readOnly()).isTrue();
		assertThat(actor.stored()).isFalse();
		assertThat(actor.hasState()).isFalse();
		assertThat(actor.createsTask()).isFalse();
		assertThat(actor.sortable()).isFalse();
		assertThat(actor.supportsUnknown()).isFalse();
		assertThat(actor.operators()).contains(Operator.EQ, Operator.NEQ, Operator.IN, Operator.HAS_VALUE,
				Operator.IS_MISSING);
		// step 15: the composer, a stored REFERENCE field: no unknown, no task, sortable, label-like operators
		FieldMetadata composer = registry.find("composer", false).orElseThrow();
		assertThat(composer.type()).isEqualTo(FieldType.REFERENCE);
		assertThat(composer.kind()).isEqualTo(FieldKind.REFERENCE);
		assertThat(composer.path()).isEqualTo("composer.name");
		assertThat(composer.stored()).isTrue();
		assertThat(composer.readOnly()).isFalse();
		assertThat(composer.hasState()).isTrue();
		assertThat(composer.supportsUnknown()).isFalse();
		assertThat(composer.needsInput()).isFalse();
		assertThat(composer.createsTask()).isFalse();
		assertThat(composer.sortable()).isTrue();
		assertThat(composer.widget()).isEqualTo("reference");
		assertThat(composer.operators()).containsExactly(Operator.EQ, Operator.NEQ, Operator.IN, Operator.HAS_VALUE,
				Operator.IS_MISSING);
		// step 20: director (movies) and creator (series), stored REFERENCE_LIST fields: no unknown, no task, not
		// sortable, IN / HAS_VALUE / IS_MISSING
		for (String key : List.of("director", "creator")) {
			FieldMetadata f = registry.find(key, false).orElseThrow();
			assertThat(f.type()).isEqualTo(FieldType.REFERENCE_LIST);
			assertThat(f.kind()).isEqualTo(FieldKind.REFERENCE_LIST);
			assertThat(f.stored()).isTrue();
			assertThat(f.readOnly()).isFalse();
			assertThat(f.hasState()).isTrue();
			assertThat(f.supportsUnknown()).isFalse();
			assertThat(f.needsInput()).isFalse();
			assertThat(f.createsTask()).isFalse();
			assertThat(f.sortable()).isFalse();
			assertThat(f.widget()).isEqualTo("reference-list");
			assertThat(f.operators()).containsExactly(Operator.IN, Operator.HAS_VALUE, Operator.IS_MISSING);
		}
		assertThat(registry.find("director", false).orElseThrow().path()).isEqualTo("directors.name");
		assertThat(registry.find("director", false).orElseThrow().appliesTo()).isEqualTo(AppliesTo.MOVIE);
		assertThat(registry.find("creator", false).orElseThrow().collection()).isEqualTo("creators");
		assertThat(registry.find("creator", false).orElseThrow().appliesTo()).isEqualTo(AppliesTo.SERIES);
		FieldMetadata releaseDate = registry.find("releaseDate", false).orElseThrow();
		assertThat(releaseDate.type()).isEqualTo(FieldType.DATE);
		assertThat(releaseDate.kind()).isEqualTo(FieldKind.COLUMN);
		assertThat(releaseDate.path()).isEqualTo("releaseDate");
		assertThat(registry.find("tag", false).orElseThrow().path()).isEqualTo("tags.name");
		assertThat(registry.find("status", false).orElseThrow().enumValues()).containsExactly("WANT_TO_WATCH",
				"WATCHED");
		FieldMetadata runtime = registry.find("runtimeMinutes", false).orElseThrow();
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
		FieldMetadata lastWatched = registry.find("lastWatched", false).orElseThrow();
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
	void labelFieldsNameTheirCollection() {
		assertThat(registry.find("tag", false).orElseThrow().collection()).isEqualTo("tags");
		assertThat(registry.find("genre", false).orElseThrow().collection()).isEqualTo("genres");
		assertThatThrownBy(() -> registry.find("title", false).orElseThrow().collection())
			.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void hiddenFieldOnlyExistsInFullMode() {
		assertThat(registry.fields(false)).extracting(FieldMetadata::key).doesNotContain("hidden");
		assertThat(registry.find("hidden", false)).isEmpty();
		assertThat(registry.find("hidden", false)).isEqualTo(registry.find("noSuchField", false));
		assertThat(registry.find("hidden", true)).isPresent();
		assertThat(registry.fieldsFor(EntryType.MOVIE, false)).extracting(FieldMetadata::key)
				.doesNotContain("hidden");
	}

	@Test
	void fieldsForTypeOnlyListApplicableFields() {
		List<String> movie = registry.fieldsFor(EntryType.MOVIE, false).stream().map(FieldMetadata::key).toList();
		List<String> series = registry.fieldsFor(EntryType.SERIES, false).stream().map(FieldMetadata::key).toList();
		assertThat(movie).contains("runtimeMinutes", "lastWatched", "title")
				.doesNotContain("seriesStatus", "seasonCount", "totalEpisodes", "watchthroughStatus");
		assertThat(series).contains("seriesStatus", "seasonCount", "totalEpisodes", "watchthroughStatus", "title")
				.doesNotContain("runtimeMinutes", "lastWatched");
	}

	// --- startup check -----------------------------------------------------------------------------------------

	@Test
	void missingRowFailsStartup() {
		List<FieldDefinition> rows = migrationRows();
		rows.removeIf(r -> r.getFieldKey().equals("releaseDate"));
		assertThatThrownBy(() -> new FieldMetadataService(Entry.class, rows)).isInstanceOf(FieldMappingException.class)
				.hasMessageContaining("'releaseDate' is declared in code but has no field_definition row");
	}

	@Test
	void rowWithoutAnnotationFailsStartup() {
		List<FieldDefinition> rows = migrationRows();
		rows.add(row("favorite", AppliesTo.ALL, true));
		assertThatThrownBy(() -> new FieldMetadataService(Entry.class, rows)).isInstanceOf(FieldMappingException.class)
				.hasMessageContaining("'favorite' has a field_definition row but no field in code");
	}

	@Test
	void missingRowForJoinFieldFailsStartup() {
		List<FieldDefinition> rows = migrationRows();
		rows.removeIf(r -> r.getFieldKey().equals("tag"));
		assertThatThrownBy(() -> new FieldMetadataService(Entry.class, rows))
				.hasMessageContaining("'tag' is declared in code but has no field_definition row");
	}

	@Test
	void appliesToMismatchFailsStartup() {
		List<FieldDefinition> rows = migrationRows();
		rows.removeIf(r -> r.getFieldKey().equals("runtimeMinutes"));
		rows.add(row("runtimeMinutes", AppliesTo.SERIES, true));
		assertThatThrownBy(() -> new FieldMetadataService(Entry.class, rows))
				.hasMessageContaining("'runtimeMinutes' applies to MOVIE in code but to SERIES in field_definition");
	}

	@Test
	void rowForComputedFieldFailsStartup() {
		List<FieldDefinition> rows = migrationRows();
		rows.add(row("lastWatched", AppliesTo.MOVIE, false));
		assertThatThrownBy(() -> new FieldMetadataService(Entry.class, rows))
				.hasMessageContaining("'lastWatched' is a computed or search-only field but has a field_definition row");
		List<FieldDefinition> withActor = migrationRows();
		withActor.add(row("actor", AppliesTo.ALL, false));
		assertThatThrownBy(() -> new FieldMetadataService(Entry.class, withActor))
				.hasMessageContaining("'actor' is a computed or search-only field but has a field_definition row");
	}

	@Test
	void newFieldWithAnnotationAndRowIsAccepted() {
		List<FieldDefinition> rows = migrationRows();
		rows.add(new FieldDefinition("favorite", AppliesTo.MOVIE, true, 4));
		FieldMetadataService withFavorite = new FieldMetadataService(EntryWithFavorite.class, rows);
		FieldMetadata favorite = withFavorite.find("favorite", false).orElseThrow();
		assertThat(favorite.needsInput()).isTrue();
		assertThat(favorite.appliesTo()).isEqualTo(AppliesTo.MOVIE);
		assertThat(favorite.type()).isEqualTo(FieldType.BOOLEAN);
	}

	@Test
	void invalidAnnotationsFailStartup() {
		assertThatThrownBy(() -> FieldMetadataService.scan(BrokenAnnotations.class)).isInstanceOf(FieldMappingException.class)
				.hasMessageContaining("type NUMBER does not fit the Java type String")
				.hasMessageContaining("min / max only apply to NUMBER and DURATION")
				.hasMessageContaining("type MULTI cannot be declared with @EntryField")
				.hasMessageContaining("a primitive field can never be null");
	}

	@Test
	void duplicateKeyFailsStartup() {
		assertThatThrownBy(() -> new FieldMetadataService(DuplicateKey.class, List.of(row("title", AppliesTo.ALL, true),
				row("genre", AppliesTo.ALL, false), row("tag", AppliesTo.ALL, false))))
				.hasMessageContaining("'title' is declared twice");
	}

	// --- test entities -----------------------------------------------------------------------------------------

	@SuppressWarnings("unused")
	static class EntryWithFavorite {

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

		@EntryField(key = "trailer", label = "Trailer", type = FieldType.TRAILER, searchable = false)
		private String trailer;

		@EntryField(key = "favorite", label = "Favorite", type = FieldType.BOOLEAN, appliesTo = AppliesTo.MOVIE)
		private Boolean favorite;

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
