package com.pmdb.fields;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/fields}: the field registry, which the edit form, preview and query builder render from. */
@RestController
@RequestMapping("/api/fields")
public class FieldController {

	private final FieldRegistry registry;

	public FieldController(FieldRegistry registry) {
		this.registry = registry;
	}

	/**
	 * In normal mode the full-access-only fields (the {@code hidden} flag) are left out entirely.
	 * <p>
	 * There is no SessionContext yet (step 3.2), so this always answers in normal mode, the safe default. Step 3.2
	 * passes {@code sessionContext.fullAccess()} here.
	 */
	@GetMapping
	public List<FieldDto> fields() {
		return list(false);
	}

	List<FieldDto> list(boolean fullAccess) {
		return registry.fields(fullAccess).stream().map(FieldDto::of).toList();
	}

}
