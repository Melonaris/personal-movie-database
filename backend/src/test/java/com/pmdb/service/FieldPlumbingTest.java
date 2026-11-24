package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.controller.dto.entry.EntryRequest;
import com.pmdb.controller.dto.entry.EntryResponse;
import com.pmdb.controller.dto.entry.FullEntryResponse;
import com.pmdb.controller.dto.export.ExportEntry;
import com.pmdb.controller.dto.export.FullExportEntry;
import com.pmdb.controller.dto.export.ImportEntry;
import com.pmdb.controller.dto.tmdb.FullTmdbPreviewResponse;
import com.pmdb.controller.dto.tmdb.TmdbValuesResponse;
import com.pmdb.controller.mapper.ImportMapperImpl;
import com.pmdb.model.EntryInput;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.field.FieldKind;
import com.pmdb.model.field.FieldMetadata;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A field added to {@code Entry} must be carried through every typed layer. MapStruct's {@code unmappedTargetPolicy}
 * only catches target properties without a source, so a field forgotten in a <i>response</i> DTO would silently be
 * dropped while {@code fieldStates} still says KNOWN. This test reads the field metadata (the same list the app builds
 * at startup) and checks the DTOs and the model input against it. Unit test, no Spring.
 * <p>
 * Checklist: docs/architecture.md, "Checklist: adding a new field".
 */
class FieldPlumbingTest {

	/** Field keys whose JSON / record property is named differently. */
	private static String property(String key) {
		return switch (key) {
			case "tag" -> "tags";
			case "genre" -> "genres";
			case "studio" -> "studios";
			case "network" -> "networks";
			case "director" -> "directors";
			case "creator" -> "creators";
			default -> key;
		};
	}

	private static List<FieldMetadata> fields() {
		List<FieldMetadata> all = new ArrayList<>(FieldMetadataService.scan(Entry.class));
		all.addAll(FieldMetadataService.handRegistered());
		return all;
	}

	private static Set<String> components(Class<? extends Record> type) {
		return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName).collect(java.util.stream.Collectors.toSet());
	}

	@Test
	void everyColumnAndComputedFieldIsInBothEntryResponses() {
		List<String> missing = new ArrayList<>();
		for (FieldMetadata f : fields()) {
			if (f.kind() == FieldKind.JOIN || f.searchOnly()) {
				continue; // labels are tags / genres; a search-only field (step 13, actor) has no value
			}
			String property = property(f.key());
			if (!f.fullAccessOnly() && !components(EntryResponse.class).contains(property)) {
				missing.add("EntryResponse." + property);
			}
			if (!components(FullEntryResponse.class).contains(property)) {
				missing.add("FullEntryResponse." + property);
			}
		}
		assertThat(missing).as("response properties missing for fields (see architecture.md checklist)").isEmpty();
	}

	@Test
	void joinFieldsAreTheLabelListsInBothEntryResponses() {
		List<FieldMetadata> joins = fields().stream().filter(f -> f.kind() == FieldKind.JOIN).toList();
		assertThat(joins).extracting(FieldMetadata::key).containsExactlyInAnyOrder("tag", "genre", "studio", "network");
		assertThat(components(EntryResponse.class)).contains("tags", "genres", "studios", "networks");
		assertThat(components(FullEntryResponse.class)).contains("tags", "genres", "studios", "networks");
	}

	@Test
	void fullAccessOnlyFieldsAreNotInTheNormalModeResponse() {
		for (FieldMetadata f : fields()) {
			if (f.fullAccessOnly()) {
				assertThat(components(EntryResponse.class)).doesNotContain(property(f.key()));
			}
		}
	}

	/** Checklist item 8 (step 8): the export and import DTOs carry every column field (the round trip test checks the values). */
	@Test
	void everyColumnFieldIsInTheExportAndImportDtos() {
		List<String> missing = new ArrayList<>();
		for (FieldMetadata f : fields()) {
			if (f.kind() != FieldKind.COLUMN) {
				continue;
			}
			if (!f.fullAccessOnly() && !components(ExportEntry.class).contains(f.key())) {
				missing.add("ExportEntry." + f.key());
			}
			if (!components(FullExportEntry.class).contains(f.key())) {
				missing.add("FullExportEntry." + f.key());
			}
			if (!components(ImportEntry.class).contains(f.key())) {
				missing.add("ImportEntry." + f.key());
			}
		}
		assertThat(missing).as("export / import properties missing for fields (see architecture.md checklist)").isEmpty();
		assertThat(components(ExportEntry.class)).doesNotContain("hidden");
	}

	/**
	 * Checklist item 8 (review R31): {@code ImportMapper.toImported} lists every column field by hand in the
	 * {@code present} set; a field forgotten there is in the input but never written, so the import silently drops it.
	 * Every component of an {@link ImportEntry} is given a sample value, so every column key must come out present
	 * ({@code hidden} is read raw, only for a full session, and is not a plain column here).
	 */
	@Test
	void theImportMapperMarksEveryGivenColumnFieldPresent() throws Exception {
		RecordComponent[] components = ImportEntry.class.getRecordComponents();
		Class<?>[] types = Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new);
		Object[] values = new Object[components.length];
		for (int i = 0; i < components.length; i++) {
			values[i] = sample(components[i]);
		}
		ImportEntry entry = ImportEntry.class.getDeclaredConstructor(types).newInstance(values);

		Set<String> present = new ImportMapperImpl().toImported(SessionContext.NORMAL, 0, entry).input().present();

		List<String> expected = fields().stream()
			.filter(f -> f.kind() == FieldKind.COLUMN && !"hidden".equals(f.key()))
			.map(FieldMetadata::key)
			.toList();
		assertThat(present).as("column fields missing from ImportMapper.toImported's present set (architecture.md checklist, item 8)")
			.containsAll(expected);
	}

	private static Object sample(RecordComponent component) {
		Class<?> type = component.getType();
		if ("hidden".equals(component.getName())) {
			return null;
		}
		if (type.isEnum()) {
			return type.getEnumConstants()[0];
		}
		if (type == String.class) {
			return "x";
		}
		if (type == Integer.class) {
			return 1;
		}
		if (type == LocalDate.class) {
			return LocalDate.of(2000, 1, 1);
		}
		if (type == Instant.class) {
			return Instant.EPOCH;
		}
		if (type == List.class) {
			return List.of();
		}
		if (type == Set.class) {
			return Set.of();
		}
		throw new IllegalStateException("no sample for " + component.getName() + ": " + type + "; extend FieldPlumbingTest.sample");
	}

	@Test
	void everyColumnFieldIsInTheInputAndHasARequestSetter() {
		Set<String> requestMethods = Arrays.stream(EntryRequest.class.getMethods()).map(Method::getName)
			.collect(java.util.stream.Collectors.toSet());
		List<String> missing = new ArrayList<>();
		for (FieldMetadata f : fields()) {
			if (f.kind() != FieldKind.COLUMN || "hidden".equals(f.key())) {
				continue;
			}
			if (!components(EntryInput.class).contains(f.key())) {
				missing.add("EntryInput." + f.key());
			}
			String setter = "set" + Character.toUpperCase(f.key().charAt(0)) + f.key().substring(1);
			if (!requestMethods.contains(setter)) {
				missing.add("EntryRequest." + setter);
			}
		}
		assertThat(missing).as("input / request members missing for fields (see architecture.md checklist)").isEmpty();
	}

	/**
	 * Step 10: the full-mode preview is {@link TmdbValuesResponse} plus {@code hidden}, in the same order, so a TMDB
	 * field added to one shape can't be forgotten in the other (architecture.md checklist, item 7).
	 */
	@Test
	void theFullModePreviewIsTheTmdbValuesPlusHidden() {
		List<String> values = Arrays.stream(TmdbValuesResponse.class.getRecordComponents())
			.map(RecordComponent::getName)
			.toList();
		List<String> expected = new ArrayList<>(values);
		expected.add("hidden");
		assertThat(Arrays.stream(FullTmdbPreviewResponse.class.getRecordComponents()).map(RecordComponent::getName))
			.containsExactlyElementsOf(expected);
	}

}
