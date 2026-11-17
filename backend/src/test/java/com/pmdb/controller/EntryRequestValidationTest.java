package com.pmdb.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.controller.dto.entry.EntryRequest;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.field.EntryField;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.lang.reflect.Field;
import java.util.Arrays;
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
		assertThat(request).isEqualTo(declared);
	}

	private static String bounds(Long min, Long max) {
		return min + ".." + max;
	}

}
