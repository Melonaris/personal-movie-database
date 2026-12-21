package com.pmdb.controller;

import com.pmdb.controller.dto.VersionResponse;
import com.pmdb.model.properties.VersionProperties;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The version for the footer. {@code /version.json} needs no session: it is the container's health check too.
 * {@code /api/version} needs one like every {@code /api} path: an open page asks it whether its session is still the
 * same (a 401, or another build in the answer's header). Neither says anything about the data or the session's mode.
 */
@RestController
public class VersionController {

	private final VersionProperties properties;

	public VersionController(VersionProperties properties) {
		this.properties = properties;
	}

	@GetMapping({ "/version.json", "/api/version" })
	public ResponseEntity<VersionResponse> version() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new VersionResponse(properties.version()));
	}

}
