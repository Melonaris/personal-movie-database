package com.pmdb.model.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The single sign-on in front of the app (docs/architecture.md → "Login"): every request must carry its token. The app
 * refuses to start while one of the three is missing.
 *
 * @param issuer the token's {@code iss}: the SSO service's public address
 * @param jwksUri where the SSO service's public keys are
 * @param audience the token's {@code aud}: this app's host name
 */
@ConfigurationProperties(prefix = "app.sso")
public record SsoProperties(String issuer, String jwksUri, String audience) {

	public SsoProperties {
		issuer = required("APP_SSO_ISSUER", issuer);
		jwksUri = required("APP_SSO_JWKS_URI", jwksUri);
		audience = required("APP_SSO_AUDIENCE", audience);
	}

	private static String required(String name, String value) {
		if (value == null || value.isBlank()) {
			throw new IllegalStateException(name + " is missing (the single sign-on, docs/architecture.md → \"Login\").");
		}
		return value.trim();
	}

}
