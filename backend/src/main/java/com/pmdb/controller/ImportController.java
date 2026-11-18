package com.pmdb.controller;

import com.pmdb.controller.dto.export.ImportPreviewResponse;
import com.pmdb.controller.dto.export.ImportRequest;
import com.pmdb.controller.dto.export.ImportResultResponse;
import com.pmdb.controller.mapper.ImportMapper;
import com.pmdb.model.ImportResult;
import com.pmdb.model.SessionContext;
import com.pmdb.service.ImportService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Import of an export file, in two steps with the same body:
 * <ul>
 * <li>{@code POST /api/import/preview}: checks the file and reports its counts and the likely duplicates (only entries
 * the session may see); changes nothing</li>
 * <li>{@code POST /api/import}: creates the entries as new ones, except the positions in {@code skip}. All or none: an
 * invalid entry is a 400 keyed by position ({@code entries[3].title}) and nothing is written. {@code hidden} in the file
 * only counts in full mode.</li>
 * </ul>
 */
@RestController
public class ImportController {

	private final ImportService service;

	private final ImportMapper mapper;

	public ImportController(ImportService service, ImportMapper mapper) {
		this.service = service;
		this.mapper = mapper;
	}

	@PostMapping("/api/import/preview")
	public ImportPreviewResponse preview(SessionContext ctx, @Valid @RequestBody ImportRequest request) {
		return mapper.toResponse(ctx, service.preview(ctx, mapper.toImported(ctx, request)));
	}

	@PostMapping("/api/import")
	public ImportResultResponse importEntries(SessionContext ctx, @Valid @RequestBody ImportRequest request) {
		ImportResult result = service.importEntries(ctx, mapper.toImported(ctx, request), mapper.skipped(request));
		return new ImportResultResponse(result.imported(), result.skipped());
	}

}
