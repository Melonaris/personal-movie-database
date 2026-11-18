package com.pmdb.model.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Both values are BCrypt hashes, never passwords. Never log them. */
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(String passwordHashNormal, String passwordHashFull) {

	@Override
	public String toString() {
		return "AuthProperties[hashes redacted]";
	}

}
