package com.pmdb.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** A login session. Only the SHA-256 of the opaque token is stored; the scope lives only here. */
@Entity
@Table(name = "auth_session")
public class AuthSession {

	/** Hex SHA-256 of the token. Never log it. */
	@Id
	@Column(name = "token_hash", length = 64)
	private String tokenHash;

	@Column(nullable = false)
	private boolean fullAccess;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@Column(nullable = false)
	private Instant expiresAt;

	protected AuthSession() {
	}

	public AuthSession(String tokenHash, boolean fullAccess, Instant createdAt, Instant expiresAt) {
		this.tokenHash = tokenHash;
		this.fullAccess = fullAccess;
		this.createdAt = createdAt;
		this.expiresAt = expiresAt;
	}

	public String getTokenHash() {
		return tokenHash;
	}

	public boolean isFullAccess() {
		return fullAccess;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	@Override
	public String toString() {
		return "AuthSession[redacted]";
	}

}
