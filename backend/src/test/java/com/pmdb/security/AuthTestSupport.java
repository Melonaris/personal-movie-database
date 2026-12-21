package com.pmdb.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.springframework.core.env.Environment;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Stands in for the SSO service: a key pair, its public keys over HTTP (the app loads them like the real ones) and
 * tokens like the SSO service's. A test's "session" is a cookie holding such a token; {@link TestProxyFilter} turns it
 * into the header the reverse proxy sends, so the app's own token check runs in every API test.
 */
public final class AuthTestSupport {

	/** The cookie {@link TestProxyFilter} reads. The app itself knows no session cookie. */
	public static final String COOKIE = "test-session";

	static final ECKey KEY = newKey("test-key");

	private static final List<JWK> PUBLISHED = new CopyOnWriteArrayList<>(List.of(KEY.toPublicJWK()));

	private static final String JWKS_URI = serveKeys();

	private AuthTestSupport() {
	}

	/** Where the public keys are ({@code app.sso.jwks-uri}, set by {@code TestcontainersConfiguration}). */
	public static String jwksUri() {
		return JWKS_URI;
	}

	/** Publishes another signer's public key too. */
	public static void publish(JWK key) {
		PUBLISHED.add(key.toPublicJWK());
	}

	static ECKey newKey(String id) {
		try {
			return new ECKeyGenerator(Curve.P_256).keyID(id).generate();
		}
		catch (JOSEException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String serveKeys() {
		try {
			HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
			server.createContext("/jwks.json", exchange -> {
				byte[] body = new JWKSet(PUBLISHED).toString().getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(200, body.length);
				exchange.getResponseBody().write(body);
				exchange.close();
			});
			Thread.ofPlatform().daemon().start(server::start);
			return "http://127.0.0.1:" + server.getAddress().getPort() + "/jwks.json";
		}
		catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	/** A token the app accepts in the given mode, after {@code change} had its way with the claims. */
	static String token(Environment env, String mode, String sid, Consumer<JWTClaimsSet.Builder> change) {
		Instant now = Instant.now();
		JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder().issuer(env.getProperty("app.sso.issuer"))
			.audience(env.getProperty("app.sso.audience"))
			.subject("owner")
			.claim("mode", mode)
			.claim("sid", sid)
			.issueTime(Date.from(now))
			.expirationTime(Date.from(now.plusSeconds(3600)));
		change.accept(claims);
		return sign(KEY, claims.build());
	}

	static String sign(ECKey key, JWTClaimsSet claims) {
		try {
			SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(key.getKeyID()).build(), claims);
			jwt.sign(new ECDSASigner(key));
			return jwt.serialize();
		}
		catch (JOSEException e) {
			throw new IllegalStateException(e);
		}
	}

	private static Cookie session(MockMvc mvc, String mode) {
		Environment env = mvc.getDispatcherServlet().getWebApplicationContext().getEnvironment();
		return new Cookie(COOKIE, token(env, mode, UUID.randomUUID().toString(), claims -> {
		}));
	}

	/** A new session in normal mode. */
	public static Cookie normal(MockMvc mvc) {
		return session(mvc, "normal");
	}

	/** A new session in full mode. */
	public static Cookie full(MockMvc mvc) {
		return session(mvc, "full");
	}

}
