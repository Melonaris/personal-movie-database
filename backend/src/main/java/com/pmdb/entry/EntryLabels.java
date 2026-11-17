package com.pmdb.entry;

import com.pmdb.auth.SessionContext;
import com.pmdb.fields.FieldValue;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Writes the tag and genre fields of an entry. Placeholder until step 3.5, which brings the hidden-label rules.
 */
@Component
public class EntryLabels {

	/** A validated change, applied only when the whole write is valid. */
	public interface Prepared {

		void applyTo(Entry entry);

	}

	/** Validates the tag / genre inputs; errors are added to {@code errors}. */
	public Prepared prepare(SessionContext ctx, Entry entry, Map<String, FieldValue> inputs,
			Map<String, String> errors) {
		inputs.keySet().forEach(key -> errors.put(key, "tags and genres can't be set yet"));
		return e -> {
		};
	}

}
