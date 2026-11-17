package com.pmdb.controller;

import com.pmdb.controller.dto.auth.LoginRequest;
import com.pmdb.model.LoginResult;
import com.pmdb.security.SessionCookie;
import com.pmdb.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Login, logout and a session check. The responses are identical for both passwords: 204 with a cookie holding an
 * opaque token. A wrong password gets a bare 401, too many failed attempts a bare 429.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final AuthService auth;

	public AuthController(AuthService auth) {
		this.auth = auth;
	}

	@PostMapping("/login")
	public ResponseEntity<Void> login(@RequestBody(required = false) LoginRequest body, HttpServletRequest request) {
		LoginResult result = auth.attemptLogin(body == null ? null : body.password(), request.getRemoteAddr(),
				SessionCookie.read(request).orElse(null));
		return switch (result.outcome()) {
			case RATE_LIMITED -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
			case WRONG_PASSWORD -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
			case SUCCESS -> ResponseEntity.noContent()
				.header(HttpHeaders.SET_COOKIE, SessionCookie.create(result.token()).toString())
				.build();
		};
	}

	@PostMapping("/logout")
	public ResponseEntity<Void> logout(HttpServletRequest request) {
		auth.logout(SessionCookie.read(request).orElse(null));
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, SessionCookie.clear().toString()).build();
	}

	/** 204 while the session is valid, otherwise 401 from the security layer. Says nothing about the mode. */
	@GetMapping("/session")
	public ResponseEntity<Void> session() {
		return ResponseEntity.noContent().build();
	}

}
