package com.pmdb.service;

import com.pmdb.model.entity.AuthSession;
import com.pmdb.repository.AuthSessionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The demo helpers behind {@code /api/demo/**} (demo build only; docs/architecture.md → "Demo build"). None of them
 * returns data, so a normal session learns nothing from them.
 */
@Service
public class DemoService {

	private final AuthSessionRepository sessions;

	private final Clock clock;

	public DemoService(AuthSessionRepository sessions, Clock clock) {
		this.sessions = sessions;
		this.clock = clock;
	}

	/**
	 * Ends the session of {@code token} as if its 8 hours had run out: its expiry becomes now, so the next request with
	 * it is the expired session's bare 401 (the row stays until the cleanup job removes it). No-op without a session.
	 */
	@Transactional
	public void expire(String token) {
		if (token == null || token.isBlank()) {
			return;
		}
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		sessions.findById(SessionTokens.hash(token))
			.ifPresent(s -> sessions.save(new AuthSession(s.getTokenHash(), s.isFullAccess(), s.getCreatedAt(), now)));
	}

}
