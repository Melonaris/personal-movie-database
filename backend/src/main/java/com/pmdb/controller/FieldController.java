package com.pmdb.controller;

import com.pmdb.controller.dto.field.FieldResponse;
import com.pmdb.controller.mapper.FieldMapper;
import com.pmdb.security.SessionContext;
import com.pmdb.service.FieldMetadataService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/fields}: the field metadata, which the edit form, preview and query builder render from. */
@RestController
@RequestMapping("/api/fields")
public class FieldController {

	private final FieldMetadataService metadata;

	private final FieldMapper mapper;

	public FieldController(FieldMetadataService metadata, FieldMapper mapper) {
		this.metadata = metadata;
		this.mapper = mapper;
	}

	/** In normal mode the full-access-only fields (the {@code hidden} flag) are left out entirely. */
	@GetMapping
	public List<FieldResponse> fields(SessionContext ctx) {
		return mapper.toResponses(metadata.fields(ctx.fullAccess()));
	}

}
