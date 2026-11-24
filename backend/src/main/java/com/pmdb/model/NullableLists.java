package com.pmdb.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Copies of lists that may hold null items (step 20: names and file references the validation reports, which
 * {@code List.copyOf} would refuse with a NullPointerException before the validation could say what is wrong).
 */
final class NullableLists {

	private NullableLists() {
	}

	/** An unmodifiable copy that keeps null items; null for null. */
	static <T> List<T> copy(List<T> list) {
		return list == null ? null : Collections.unmodifiableList(new ArrayList<>(list));
	}

	/** Like {@link #copy}, but an empty list for null. */
	static <T> List<T> copyOrEmpty(List<T> list) {
		return list == null ? List.of() : copy(list);
	}

}
