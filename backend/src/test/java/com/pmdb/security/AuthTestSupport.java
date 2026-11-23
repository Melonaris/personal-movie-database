package com.pmdb.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.pmdb.TestSupplement;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * The dummy passwords behind the test hashes in {@code src/test/resources/application.properties}. A build profile
 * that brings hashes of its own (docs/architecture.md → "Demo build") supplies their passwords as a test supplement
 * ({@link TestSupplement#PASSWORDS}); then those are used.
 */
public final class AuthTestSupport {

	private static final Map<String, String> SUPPLEMENT = TestSupplement.merged(Map.of(), TestSupplement.PASSWORDS);

	public static final String NORMAL_PASSWORD = SUPPLEMENT.getOrDefault("normal", "normal-test-password");

	public static final String FULL_PASSWORD = SUPPLEMENT.getOrDefault("full", "full-test-password");

	private AuthTestSupport() {
	}

	public static String loginJson(String password) {
		return "{\"password\":\"" + password + "\"}";
	}

	/** Logs in through the real endpoint and returns the session cookie. */
	public static Cookie login(MockMvc mvc, String password) throws Exception {
		MvcResult result = mvc
			.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginJson(password)))
			.andReturn();
		Cookie cookie = result.getResponse().getCookie(SessionCookie.NAME);
		if (result.getResponse().getStatus() != 204 || cookie == null) {
			throw new IllegalStateException("login failed: " + result.getResponse().getStatus());
		}
		return cookie;
	}

	public static Cookie normal(MockMvc mvc) throws Exception {
		return login(mvc, NORMAL_PASSWORD);
	}

	public static Cookie full(MockMvc mvc) throws Exception {
		return login(mvc, FULL_PASSWORD);
	}

}
