package com.pmdb.controller;

import com.pmdb.security.DemoSsoFilter;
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

	private final DemoSeeder seeder;

	private final DemoSsoFilter login;

	public DemoController(DemoService demo, DemoSeeder seeder, DemoSsoFilter login) {
		this.demo = demo;
		this.login = login;
		this.seeder = seeder;
	}

	/** Ends the current session as if it had run out; the cookie stays, so the next request shows the expired session. */
	@PostMapping("/session/expire")
	public ResponseEntity<Void> expire(HttpServletRequest request) {
		login.expire(request);
		return ResponseEntity.noContent().build();
	}

	/**
	 * Wipes the library and seeds it again (the Demo menu's "Reset data"). For any session: the answer is the same bare
	 * 204 in both modes, and the session stays.
	 */
	@PostMapping("/reset")
	public ResponseEntity<Void> reset() {
		demo.reset(seeder.load());
		return ResponseEntity.noContent().build();
	}

}
