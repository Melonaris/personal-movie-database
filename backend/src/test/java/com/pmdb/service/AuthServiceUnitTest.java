package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.pmdb.config.AuthProperties;
import com.pmdb.repository.AuthSessionRepository;
import com.pmdb.security.LoginRateLimiter;
import com.pmdb.security.SessionTokens;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Login logic without Spring: both hashes are always checked, in the same order, whatever the password. */
class AuthServiceUnitTest {

	private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(4);

	private final String normalHash = bcrypt.encode("a");

	private final String fullHash = bcrypt.encode("b");

	private final List<String> checkedHashes = new ArrayList<>();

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
		AuthSessionRepository repo = mock(AuthSessionRepository.class);
		when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
		Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
		return new AuthService(new AuthProperties(normalHash, fullHash), countingEncoder, repo, clock,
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

	@Test
	void tokensAreRandomAndOpaque() {
		String t1 = SessionTokens.newToken();
		String t2 = SessionTokens.newToken();
		assertThat(t1).hasSize(43).matches("[A-Za-z0-9_-]+").isNotEqualTo(t2);
		assertThat(SessionTokens.hash(t1)).hasSize(64).isNotEqualTo(t1);
	}

}
