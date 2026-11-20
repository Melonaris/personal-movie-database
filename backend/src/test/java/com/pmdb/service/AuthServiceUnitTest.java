package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.util.StringUtils.countOccurrencesOf;

import com.pmdb.model.LoginResult;
import com.pmdb.model.properties.AuthProperties;
import com.pmdb.repository.AuthSessionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Login logic without Spring: both hashes are always checked, in the same order, whatever the password. */
@ExtendWith(OutputCaptureExtension.class)
class AuthServiceUnitTest {

	/** The exact server-log line for a password that matches both hashes (review R38, the user's wording). */
	static final String AMBIGUOUS_LOG = "Login refused: the password matches both configured hashes"
			+ " (APP_PASSWORD_HASH_NORMAL and APP_PASSWORD_HASH_FULL)."
			+ " Create new hashes with hash-password using two different passwords.";

	private static final String SAME_PASSWORD = "same-password-for-both";

	private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(4);

	private final String normalHash = bcrypt.encode("a");

	private final String fullHash = bcrypt.encode("b");

	private final List<String> checkedHashes = new ArrayList<>();

	private final AuthSessionRepository repo = mock(AuthSessionRepository.class);

	private final PasswordEncoder countingEncoder = new PasswordEncoder() {
		@Override
		public String encode(CharSequence raw) {
			return bcrypt.encode(raw);
		}

		@Override
		public boolean matches(CharSequence raw, String encoded) {
			checkedHashes.add(encoded);
			return bcrypt.matches(raw, encoded);
		}
	};

	private AuthService service() {
		return service(normalHash, fullHash);
	}

	private AuthService service(String normal, String full) {
		when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
		Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
		return new AuthService(new AuthProperties(normal, full), countingEncoder, repo, clock,
				new LoginRateLimiter(5, Duration.ofMinutes(1), clock));
	}

	@Test
	void everyLoginChecksBothHashes() {
		AuthService service = service();
		for (String password : new String[] { "a", "b", "wrong", "", null }) {
			checkedHashes.clear();
			service.login(password);
			assertThat(checkedHashes).as("password %s", password).containsExactly(normalHash, fullHash);
		}
	}

	@Test
	void eitherPasswordGivesAToken() {
		AuthService service = service();
		assertThat(service.login("a")).isPresent();
		assertThat(service.login("b")).isPresent();
		assertThat(service.login("c")).isEmpty();
	}

	/**
	 * BCrypt salts every hash, so hashing the same password twice gives two different strings the startup check can't
	 * tell apart. Such a password is refused like a wrong one, after checking both hashes as always.
	 */
	@Test
	void aPasswordMatchingBothHashesIsRefusedLikeAWrongOne(CapturedOutput output) {
		String first = bcrypt.encode(SAME_PASSWORD);
		String second = bcrypt.encode(SAME_PASSWORD);
		assertThat(first).isNotEqualTo(second);
		AuthService service = service(first, second);

		checkedHashes.clear();
		assertThat(service.login(SAME_PASSWORD)).isEmpty();
		assertThat(checkedHashes).containsExactly(first, second);
		verify(repo, never()).save(any());

		assertThat(countOccurrencesOf(output.getAll(), AMBIGUOUS_LOG)).as("the log line appears exactly once")
			.isEqualTo(1);
		assertThat(output.getAll()).contains("ERROR")
			.doesNotContain(SAME_PASSWORD)
			.doesNotContain(first)
			.doesNotContain(second)
			.doesNotContain(first.substring(7))
			.doesNotContain(second.substring(7));
	}

	@Test
	void aPasswordMatchingBothHashesCountsAsAFailedLogin(CapturedOutput output) {
		AuthService service = service(bcrypt.encode(SAME_PASSWORD), bcrypt.encode(SAME_PASSWORD));
		for (int i = 0; i < 5; i++) {
			assertThat(service.attemptLogin(SAME_PASSWORD, "client", null)).isEqualTo(LoginResult.WRONG_PASSWORD);
		}
		assertThat(service.attemptLogin(SAME_PASSWORD, "client", null)).isEqualTo(LoginResult.RATE_LIMITED);
		// a blocked attempt is not checked, so it logs nothing
		assertThat(countOccurrencesOf(output.getAll(), AMBIGUOUS_LOG)).isEqualTo(5);
	}

	@Test
	void aWrongPasswordLogsNothing(CapturedOutput output) {
		AuthService service = service();
		assertThat(service.login("wrong")).isEmpty();
		assertThat(output.getAll()).doesNotContain("Login refused");
	}

	@Test
	void tokensAreRandomAndOpaque() {
		String t1 = SessionTokens.newToken();
		String t2 = SessionTokens.newToken();
		assertThat(t1).hasSize(43).matches("[A-Za-z0-9_-]+").isNotEqualTo(t2);
		assertThat(SessionTokens.hash(t1)).hasSize(64).isNotEqualTo(t1);
	}

}
