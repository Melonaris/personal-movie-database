package com.pmdb.controller;

import com.pmdb.controller.dto.VersionResponse;
import com.pmdb.model.properties.VersionProperties;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The version for the footer, which is also on the login page: outside {@code /api}, so it needs no session (like the
 * app's own files). It says nothing about the data or the session's mode.
 */
@RestController
public class VersionController {

	private final VersionProperties properties;

	public VersionController(VersionProperties properties) {
		this.properties = properties;
	}

	@GetMapping("/version.json")
	public ResponseEntity<VersionResponse> version() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new VersionResponse(properties.version()));
	}

}
