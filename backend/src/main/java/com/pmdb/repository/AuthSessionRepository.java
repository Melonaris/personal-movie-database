package com.pmdb.repository;

import com.pmdb.model.entity.AuthSession;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/** Login sessions, keyed by the hex SHA-256 of the token. */
public interface AuthSessionRepository extends JpaRepository<AuthSession, String> {

	/** Deletes every session that expired at or before {@code now}; returns how many. */
	@Modifying
	@Transactional
	@Query("delete from AuthSession s where s.expiresAt <= :now")
	int deleteExpired(Instant now);

}
