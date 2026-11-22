package com.pmdb.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.controller.dto.cast.CastPickRequest;
import com.pmdb.controller.dto.entry.EntryRequest;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.field.EntryField;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The Bean Validation bounds of {@link EntryRequest} are the {@code @EntryField} min / max of {@link Entry} (which
 * also go to the frontend through /api/fields), so the two can't drift apart.
 */
class EntryRequestValidationTest {

	@Test
	void requestBoundsMatchTheFieldMetadata() {
		Map<String, String> declared = new TreeMap<>();
		for (Field f : Entry.class.getDeclaredFields()) {
			EntryField a = f.getAnnotation(EntryField.class);
			if (a != null && (a.min() != Long.MIN_VALUE || a.max() != Long.MAX_VALUE)) {
				declared.put(f.getName(), bounds(a.min() == Long.MIN_VALUE ? null : a.min(),
						a.max() == Long.MAX_VALUE ? null : a.max()));
			}
		}
		Map<String, String> request = new TreeMap<>();
		Arrays.stream(EntryRequest.class.getDeclaredFields())
			.filter(f -> f.isAnnotationPresent(Min.class) || f.isAnnotationPresent(Max.class))
			.forEach(f -> request.put(f.getName(),
					bounds(f.isAnnotationPresent(Min.class) ? f.getAnnotation(Min.class).value() : null,
							f.isAnnotationPresent(Max.class) ? f.getAnnotation(Max.class).value() : null)));
		assertThat(declared).isNotEmpty();
		// step 15: tmdbComposerId is no column field (a TMDB person id for the REFERENCE field composer)
		assertThat(request.remove("tmdbComposerId")).isEqualTo(bounds(1L, null));
		assertThat(request).isEqualTo(declared);
	}

	/** Step 13: {@code addCast} items (at most 200; a key of at most 100 characters; a character of at most 200). */
	@Test
	void addCastIsValidated() {
		try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
			Validator validator = factory.getValidator();
			EntryRequest ok = new EntryRequest();
			ok.setAddCast(List.of(new CastPickRequest(1, "x".repeat(200), "x".repeat(200), null),
					new CastPickRequest(2, null, null, true)));
			ok.setRemoveCast(Collections.nCopies(200, java.util.UUID.randomUUID()));
			assertThat(validator.validate(ok)).isEmpty();
			assertThat(ok.getPresentFields()).as("no field").isEmpty();

			EntryRequest bad = new EntryRequest();
			bad.setAddCast(Arrays.asList(new CastPickRequest(null, "x", null, null),
					new CastPickRequest(1, "x".repeat(201), null, null), new CastPickRequest(1, "x", "x".repeat(201), null),
					null));
			bad.setRemoveCast(Arrays.asList(java.util.UUID.randomUUID(), null));
			assertThat(validator.validate(bad)).extracting(v -> v.getPropertyPath().toString())
				.containsExactlyInAnyOrder("addCast[0].tmdbPersonId", "addCast[1].tmdbCharacter", "addCast[2].character",
						"addCast[3].<list element>", "removeCast[1].<list element>");

			EntryRequest tooMany = new EntryRequest();
			tooMany.setAddCast(Collections.nCopies(201, new CastPickRequest(1, null, null, null)));
			tooMany.setRemoveCast(Collections.nCopies(201, java.util.UUID.randomUUID()));
			assertThat(validator.validate(tooMany)).extracting(v -> v.getPropertyPath().toString())
				.containsExactlyInAnyOrder("addCast", "removeCast");
		}
	}

	private static String bounds(Long min, Long max) {
		return min + ".." + max;
	}

}
