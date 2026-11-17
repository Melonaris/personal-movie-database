package com.pmdb.security;

import com.pmdb.service.LoginService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes expired session rows. Expired sessions are already rejected on every request; this only tidies up. */
@Component
public class SessionCleanupJob {

	private static final Logger log = LoggerFactory.getLogger(SessionCleanupJob.class);

	private final LoginService login;

	public SessionCleanupJob(LoginService login) {
		this.login = login;
	}

	@Scheduled(fixedDelayString = "${app.auth.session-cleanup-interval:PT1H}", initialDelayString = "PT1M")
	public void deleteExpiredSessions() {
		int deleted = login.deleteExpired();
		if (deleted > 0) {
			log.debug("Deleted {} expired sessions", deleted);
		}
	}

}
