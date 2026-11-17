package com.pmdb.fields;

import com.pmdb.security.SessionContext;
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

	/** In normal mode the full-access-only fields (the {@code hidden} flag) are left out entirely. */
	@GetMapping
	public List<FieldDto> fields(SessionContext ctx) {
		return list(ctx.fullAccess());
	}

	List<FieldDto> list(boolean fullAccess) {
		return registry.fields(fullAccess).stream().map(FieldDto::of).toList();
	}

}
