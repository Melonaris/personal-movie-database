package com.pmdb.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import org.springframework.http.ResponseCookie;

/**
 * The session cookie: HttpOnly (JavaScript can't read it), Secure (browsers treat localhost as a secure context),
 * SameSite=Strict, and a browser-session cookie (no Max-Age), so closing the browser also logs out. The server-side
 * session still expires 8 hours after login.
 */
public final class SessionCookie {

	public static final String NAME = "pmdb_session";

	private SessionCookie() {
	}

	public static ResponseCookie create(String token) {
		return base(token).build();
	}

	public static ResponseCookie clear() {
		return base("").maxAge(Duration.ZERO).build();
	}

	private static ResponseCookie.ResponseCookieBuilder base(String value) {
		return ResponseCookie.from(NAME, value).httpOnly(true).secure(true).sameSite("Strict").path("/");
	}

	public static Optional<String> read(HttpServletRequest request) {
		Cookie[] cookies = request.getCookies();
		if (cookies == null) {
			return Optional.empty();
		}
		return Arrays.stream(cookies)
			.filter(c -> NAME.equals(c.getName()))
			.map(Cookie::getValue)
			.filter(v -> v != null && !v.isBlank())
			.findFirst();
	}

}
