package com.pmdb.auth;

import com.pmdb.security.LoginRateLimiter;
import com.pmdb.security.SessionCookie;
import com.pmdb.service.LoginService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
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
public class LoginController {

	private final LoginService login;

	private final LoginRateLimiter rateLimiter;

	public LoginController(LoginService login, LoginRateLimiter rateLimiter) {
		this.login = login;
		this.rateLimiter = rateLimiter;
	}

	public record LoginRequest(String password) {

		@Override
		public String toString() {
			return "LoginRequest[redacted]";
		}

	}

	@PostMapping("/login")
	public ResponseEntity<Void> login(@RequestBody(required = false) LoginRequest body, HttpServletRequest request) {
		String client = request.getRemoteAddr();
		if (!rateLimiter.allowed(client)) {
			return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
		}
		Optional<String> token = login.login(body == null ? null : body.password());
		if (token.isEmpty()) {
			rateLimiter.recordFailure(client);
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
		}
		rateLimiter.recordSuccess(client);
		// a new login replaces the session this browser had before
		SessionCookie.read(request).ifPresent(login::logout);
		return ResponseEntity.noContent()
			.header(HttpHeaders.SET_COOKIE, SessionCookie.create(token.get()).toString())
			.build();
	}

	@PostMapping("/logout")
	public ResponseEntity<Void> logout(HttpServletRequest request) {
		SessionCookie.read(request).ifPresent(login::logout);
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, SessionCookie.clear().toString()).build();
	}

	/** 204 while the session is valid, otherwise 401 from the security layer. Says nothing about the mode. */
	@GetMapping("/session")
	public ResponseEntity<Void> session() {
		return ResponseEntity.noContent().build();
	}

}
