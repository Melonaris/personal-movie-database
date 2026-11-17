package com.pmdb.service;

import com.pmdb.config.AuthProperties;
import com.pmdb.model.LoginResult;
import com.pmdb.model.entity.AuthSession;
import com.pmdb.repository.AuthSessionRepository;
import com.pmdb.security.LoginRateLimiter;
import com.pmdb.security.SessionTokens;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Login with two passwords. The password is checked against <b>both</b> hashes every time, so the response time is
 * the same for either password (and for a wrong one). Either match creates the same kind of random token; only the
 * session row knows whether it has full access. Failed logins are rate-limited per client address.
 */
@Service
public class AuthService {

	/** Fixed session length from login; activity does not extend it. */
	public static final Duration SESSION_LENGTH = Duration.ofHours(8);

	private final AuthProperties props;

	private final PasswordEncoder encoder;

	private final AuthSessionRepository sessions;

	private final Clock clock;

	private final LoginRateLimiter rateLimiter;

	public AuthService(AuthProperties props, PasswordEncoder encoder, AuthSessionRepository sessions, Clock clock,
			LoginRateLimiter rateLimiter) {
		this.props = props;
		this.encoder = encoder;
		this.sessions = sessions;
		this.clock = clock;
		this.rateLimiter = rateLimiter;
	}

	/**
	 * A login attempt from {@code client} (its address). While the client is blocked, the password is not even
	 * checked. On success the session the browser had before ({@code previousToken}, may be null) is deleted: a new
	 * login replaces it.
	 */
	@Transactional
	public LoginResult attemptLogin(String password, String client, String previousToken) {
		if (!rateLimiter.allowed(client)) {
			return LoginResult.RATE_LIMITED;
		}
		Optional<String> token = login(password);
		if (token.isEmpty()) {
			rateLimiter.recordFailure(client);
			return LoginResult.WRONG_PASSWORD;
		}
		rateLimiter.recordSuccess(client);
		logout(previousToken);
		return LoginResult.success(token.get());
	}

	/** Returns the new session token, or empty if the password matches neither hash. */
	@Transactional
	public Optional<String> login(String password) {
		String candidate = password == null ? "" : password;
		// Both checks always run (no short-circuit), so the timing doesn't depend on which password was used.
		boolean normal = encoder.matches(candidate, props.passwordHashNormal().trim());
		boolean full = encoder.matches(candidate, props.passwordHashFull().trim());
		if (!normal && !full) {
			return Optional.empty();
		}
		String token = SessionTokens.newToken();
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		sessions.save(new AuthSession(SessionTokens.hash(token), full, now, now.plus(SESSION_LENGTH)));
		return Optional.of(token);
	}

	/** The session of a token, if it exists and has not expired. */
	@Transactional(readOnly = true)
	public Optional<AuthSession> find(String token) {
		if (token == null || token.isBlank()) {
			return Optional.empty();
		}
		Instant now = clock.instant();
		return sessions.findById(SessionTokens.hash(token)).filter(s -> s.getExpiresAt().isAfter(now));
	}

	/** Deletes the session row of the token (no-op if there is none). */
	@Transactional
	public void logout(String token) {
		if (token != null && !token.isBlank()) {
			sessions.deleteById(SessionTokens.hash(token));
		}
	}

	/** Deletes expired session rows; returns how many. */
	@Transactional
	public int deleteExpired() {
		return sessions.deleteExpired(clock.instant());
	}

}
