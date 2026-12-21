package com.pmdb.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.pmdb.model.properties.SsoProperties;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The demo's stand-in for the SSO service (demo build only; docs/architecture.md → "Demo build"): the two demo
 * passwords, sessions in memory and tokens like the real ones, signed with a key made at the start. The app's own token
 * check is the real one; it loads this key from {@code /dev/jwks.json} ({@link DemoSsoFilter}).
 */
@Component
public class DemoSso {

	/** The demo's {@code APP_SSO_ISSUER} (docker/demo.env); {@link DemoConfigGuard} accepts no other. */
	public static final String ISSUER = "http://sso.demo.invalid";

	public static final String NORMAL_PASSWORD = "demo-normal";

	public static final String FULL_PASSWORD = "demo-full";

	private static final Map<String, String> MODES = Map.of(NORMAL_PASSWORD, "normal", FULL_PASSWORD, "full");

	private final SsoProperties props;

	private final ECKey key;

	/** Session id (the cookie's value and the token's {@code sid}) to its mode. */
	private final Map<String, String> sessions = new ConcurrentHashMap<>();

	public DemoSso(SsoProperties props) {
		this.props = props;
		try {
			this.key = new ECKeyGenerator(Curve.P_256).keyID("demo-" + UUID.randomUUID()).generate();
		}
		catch (JOSEException e) {
			throw new IllegalStateException(e);
		}
	}

	/** A new session, or empty for any password but the two. */
	Optional<String> login(String password) {
		String mode = password == null ? null : MODES.get(password);
		if (mode == null) {
			return Optional.empty();
		}
		String id = UUID.randomUUID().toString();
		sessions.put(id, mode);
		return Optional.of(id);
	}

	void end(String id) {
		sessions.remove(id);
	}

	/** Full to normal, in the same session. */
	void leaveFull(String id) {
		sessions.computeIfPresent(id, (k, mode) -> "normal");
	}

	ECKey publicKey() {
		return key.toPublicJWK();
	}

	/** A token of the session for one request, or empty if there is no such session. */
	Optional<String> token(String id) {
		String mode = sessions.get(id);
		if (mode == null) {
			return Optional.empty();
		}
		Instant now = Instant.now();
		SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(key.getKeyID()).build(),
				new JWTClaimsSet.Builder().issuer(props.issuer())
					.audience(props.audience())
					.subject("owner")
					.claim("mode", mode)
					.claim("sid", id)
					.issueTime(Date.from(now))
					.expirationTime(Date.from(now.plusSeconds(60)))
					.build());
		try {
			jwt.sign(new ECDSASigner(key));
		}
		catch (JOSEException e) {
			throw new IllegalStateException(e);
		}
		return Optional.of(jwt.serialize());
	}

}
