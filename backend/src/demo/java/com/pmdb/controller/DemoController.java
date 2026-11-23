package com.pmdb.controller;

import com.pmdb.security.SessionCookie;
import com.pmdb.service.DemoService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The demo helpers (demo build only; plan.md → Feature 10 "What the demo adds"). Behind the session like every
 * {@code /api} path, for both modes; each answers 204 without a body.
 */
@RestController
@RequestMapping("/api/demo")
public class DemoController {

	private final DemoService demo;

	public DemoController(DemoService demo) {
		this.demo = demo;
	}

	/** Ends the current session as if it had run out; the cookie stays, so the next request shows the expired session. */
	@PostMapping("/session/expire")
	public ResponseEntity<Void> expire(HttpServletRequest request) {
		demo.expire(SessionCookie.read(request).orElse(null));
		return ResponseEntity.noContent().build();
	}

}
