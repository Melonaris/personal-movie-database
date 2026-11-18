package com.pmdb.controller;

import com.pmdb.controller.dto.export.ExportResponse;
import com.pmdb.controller.mapper.ExportMapper;
import com.pmdb.model.SessionContext;
import com.pmdb.service.ExportService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/export}: every entry the session may see, as one JSON file for download. Normal mode gets no hidden
 * entry, label or property; full mode gets everything, including {@code hidden}.
 */
@RestController
public class ExportController {

	private final ExportService export;

	private final ExportMapper mapper;

	public ExportController(ExportService export, ExportMapper mapper) {
		this.export = export;
		this.mapper = mapper;
	}

	@GetMapping("/api/export")
	public ResponseEntity<ExportResponse> export(SessionContext ctx) {
		Instant now = Instant.now();
		String filename = "pmdb-export-" + LocalDate.ofInstant(now, ZoneOffset.UTC) + ".json";
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
			.body(mapper.toResponse(ctx, export.export(ctx), now));
	}

}
