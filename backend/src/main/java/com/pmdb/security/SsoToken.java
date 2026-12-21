package com.pmdb.security;

import com.pmdb.model.SessionContext;
import com.pmdb.model.properties.SsoProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;

/** What the SSO service's token must say, and the session it stands for. The signature is the decoder's business. */
public final class SsoToken {

	/** Tokens live about a minute; a little slack for clocks, not the default minute. */
	private static final Duration CLOCK_SKEW = Duration.ofSeconds(5);

	private static final String FULL = "full";

	private SsoToken() {
	}

	/** Everything a token must satisfy besides its signature. */
	public static OAuth2TokenValidator<Jwt> validator(SsoProperties sso) {
		return new DelegatingOAuth2TokenValidator<>(List.of(new JwtClaimValidator<Instant>("exp", Objects::nonNull),
				new JwtTimestampValidator(CLOCK_SKEW), new JwtIssuerValidator(sso.issuer()),
				new JwtClaimValidator<List<String>>("aud", aud -> aud != null && aud.contains(sso.audience())),
				// Object: a claim of another type (an array, a number) is refused, not a crash
				new JwtClaimValidator<Object>("mode", mode -> "normal".equals(mode) || FULL.equals(mode)),
				new JwtClaimValidator<Object>("sid", sid -> sid instanceof String s && !s.isBlank())));
	}

	/**
	 * The session of a verified token. Its key is the SSO session and the mode: leaving the full mode keeps the SSO
	 * session, but what was handed out before (the ranking's round tokens) must not work in the other mode.
	 */
	static SessionAuthentication session(Jwt token) {
		String mode = token.getClaimAsString("mode");
		return new SessionAuthentication(new SessionContext(FULL.equals(mode)), mode + ":" + token.getClaimAsString("sid"));
	}

}
