package com.pmdb.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** The dummy passwords behind the test hashes in {@code src/test/resources/application.properties}. */
public final class AuthTestSupport {

	public static final String NORMAL_PASSWORD = "normal-test-password";

	public static final String FULL_PASSWORD = "full-test-password";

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

	/** Runs code as if inside a request of the given session (for service-level tests). */
	public static <T> T as(SessionContext ctx, java.util.function.Supplier<T> code) {
		var previous = org.springframework.security.core.context.SecurityContextHolder.getContext();
		var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
		context.setAuthentication(new SessionAuthentication(ctx));
		org.springframework.security.core.context.SecurityContextHolder.setContext(context);
		try {
			return code.get();
		}
		finally {
			org.springframework.security.core.context.SecurityContextHolder.setContext(previous);
		}
	}

}
