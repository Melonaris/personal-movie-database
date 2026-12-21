package com.pmdb.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.PlainHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.properties.SsoProperties;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The login is the SSO service's token and nothing else: which tokens count, what is open, and CSRF. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SsoTokenTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	Environment env;

	private MockHttpServletResponse call(MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request).andReturn().getResponse();
	}

	private MockHttpServletResponse with(String authorization) throws Exception {
		return call(get("/api/fields").header("Authorization", authorization));
	}

	private String token(String mode, Consumer<JWTClaimsSet.Builder> change) {
		return AuthTestSupport.token(env, mode, "session-1", change);
	}

	private String token(String mode) {
		return token(mode, claims -> {
		});
	}

	@Test
	void aValidTokenOpensTheAppInItsMode() throws Exception {
		MockHttpServletResponse normal = with("Bearer " + token("normal"));
		MockHttpServletResponse full = with("Bearer " + token("full"));
		assertThat(normal.getStatus()).isEqualTo(200);
		assertThat(full.getStatus()).isEqualTo(200);
		assertThat(normal.getContentAsString()).doesNotContain("\"hidden\"");
		assertThat(full.getContentAsString()).contains("\"hidden\"");
	}

	@Test
	void withoutATokenEverythingButTheVersionIsABare401() throws Exception {
		for (String url : List.of("/", "/index.html", "/entries/x", "/api/fields", "/api/version", "/api/nothing-here")) {
			MockHttpServletResponse r = call(get(url));
			assertThat(r.getStatus()).as(url).isEqualTo(401);
			assertThat(r.getContentAsString()).as(url).isEmpty();
			assertThat(r.getHeader(SsoTokenFilter.BUILD_HEADER)).as(url).isNull();
		}
		assertThat(call(get("/version.json")).getStatus()).isEqualTo(200);
	}

	@Test
	void anyOtherTokenIsRefused() throws Exception {
		Instant now = Instant.now();
		JWTClaimsSet good = SignedJWT.parse(token("full")).getJWTClaimsSet();
		SignedJWT hmac = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).keyID("test-key").build(), good);
		hmac.sign(new MACSigner(AuthTestSupport.KEY.toPublicJWK().toJSONString()));
		String valid = token("normal");
		String[] parts = valid.split("\\.");
		String fullPayload = token("full").split("\\.")[1];
		Map<String, String> bad = Map.ofEntries(
				Map.entry("expired", token("full", c -> c.expirationTime(Date.from(now.minusSeconds(30))))),
				Map.entry("no expiry", token("full", c -> c.expirationTime(null))),
				Map.entry("another issuer", token("full", c -> c.issuer("https://elsewhere.example"))),
				Map.entry("another app", token("full", c -> c.audience("budget.example"))),
				Map.entry("no audience", token("full", c -> c.audience((String) null))),
				Map.entry("no mode", token("full", c -> c.claim("mode", null))),
				Map.entry("unknown mode", token("FULL")),
				Map.entry("mode of another type", token("full", c -> c.claim("mode", List.of("full")))),
				Map.entry("no session", token("full", c -> c.claim("sid", null))),
				Map.entry("another key", AuthTestSupport.sign(AuthTestSupport.newKey("test-key"), good)),
				Map.entry("an unknown key", AuthTestSupport.sign(AuthTestSupport.newKey("other"), good)),
				Map.entry("unsigned", new PlainJWT(new PlainHeader(), good).serialize()),
				Map.entry("signed with the public key as a secret", hmac.serialize()),
				Map.entry("the mode swapped", parts[0] + "." + fullPayload + "." + parts[2]),
				Map.entry("garbage", "x.y.z"), Map.entry("empty", ""));
		for (Map.Entry<String, String> e : bad.entrySet()) {
			MockHttpServletResponse r = with("Bearer " + e.getValue());
			assertThat(r.getStatus()).as(e.getKey()).isEqualTo(401);
			assertThat(r.getContentAsString()).as(e.getKey()).isEmpty();
		}
		assertThat(with("Basic " + valid).getStatus()).isEqualTo(401);
	}

	/** The mode is the signed one: what a client could send itself counts for nothing. */
	@Test
	void theModeComesFromTheTokenOnly() throws Exception {
		MockHttpServletResponse r = call(get("/api/fields").header("Authorization", "Bearer " + token("normal"))
			.header("X-Sso-Mode", "full")
			.cookie(new Cookie("mode", "full")));
		assertThat(r.getStatus()).isEqualTo(200);
		assertThat(r.getContentAsString()).doesNotContain("\"hidden\"");
	}

	@Test
	void everyAnswerNamesTheBuildOfTheSession() throws Exception {
		for (String url : List.of("/", "/api/version", "/api/fields", "/api/nothing-here")) {
			assertThat(call(get(url).header("Authorization", "Bearer " + token("normal")))
				.getHeaders(SsoTokenFilter.BUILD_HEADER)).as(url).containsExactly(SsoTokenFilter.NORMAL_BUILD_ID);
			assertThat(call(get(url).header("Authorization", "Bearer " + token("full")))
				.getHeaders(SsoTokenFilter.BUILD_HEADER)).as(url).containsExactly(SsoTokenFilter.FULL_BUILD_ID);
		}
	}

	/** Another site of the domain can make the browser send the login, but can't read or set the CSRF pair. */
	@Test
	void aWriteNeedsTheCsrfTokenTheAppHandedOut() throws Exception {
		String authorization = "Bearer " + token("normal");
		assertThat(call(post("/api/ranking/rounds").header("Authorization", authorization)).getStatus()).isEqualTo(403);
		Cookie csrf = call(get("/").header("Authorization", authorization)).getCookie("XSRF-TOKEN");
		assertThat(csrf).isNotNull();
		assertThat(csrf.isHttpOnly()).as("the frontend reads it").isFalse();
		// it stays the same from request to request, so requests that run side by side can't spoil each other's
		assertThat(call(get("/api/fields").header("Authorization", authorization).cookie(csrf)).getCookie("XSRF-TOKEN")).isNull();
		assertThat(call(post("/api/ranking/rounds").header("Authorization", authorization).cookie(csrf)).getStatus())
			.isEqualTo(403);
		// past the CSRF check: the empty round itself is refused
		assertThat(call(post("/api/ranking/rounds").header("Authorization", authorization)
			.contentType("application/json")
			.content("{}")
			.cookie(csrf)
			.header("X-XSRF-TOKEN", csrf.getValue())).getStatus()).isEqualTo(400);
	}

	@Test
	void theOldLoginIsGone() throws Exception {
		Cookie session = AuthTestSupport.normal(mvc);
		for (String url : List.of("/api/auth/login", "/api/auth/logout")) {
			assertThat(call(post(url).cookie(session)).getStatus()).as(url).isEqualTo(404);
		}
		assertThat(call(get("/api/auth/session").cookie(session)).getStatus()).isEqualTo(404);
	}

	/** Leaving the full mode keeps the SSO session, so its id alone must not be the key. */
	@Test
	void theSessionKeyIsTheSsoSessionAndTheMode() {
		SessionAuthentication normal = SsoToken.session(jwt("normal", "s1"));
		SessionAuthentication full = SsoToken.session(jwt("full", "s1"));
		assertThat(normal.getPrincipal().fullAccess()).isFalse();
		assertThat(full.getPrincipal().fullAccess()).isTrue();
		assertThat(normal.getSessionKey()).isNotEqualTo(full.getSessionKey())
			.isNotEqualTo(SsoToken.session(jwt("normal", "s2")).getSessionKey())
			.isEqualTo(SsoToken.session(jwt("normal", "s1")).getSessionKey());
		assertThat(normal.toString()).doesNotContain("s1");
	}

	private static Jwt jwt(String mode, String sid) {
		return Jwt.withTokenValue("t").header("alg", "ES256").claim("mode", mode).claim("sid", sid).build();
	}

	@Test
	void theAppRefusesToStartWithoutTheSsoSettings() {
		assertThatThrownBy(() -> new SsoProperties(" ", "http://k", "a")).hasMessageContaining("APP_SSO_ISSUER is missing");
		assertThatThrownBy(() -> new SsoProperties("i", null, "a")).hasMessageContaining("APP_SSO_JWKS_URI is missing");
		assertThatThrownBy(() -> new SsoProperties("i", "http://k", "")).hasMessageContaining("APP_SSO_AUDIENCE is missing");
	}

}
