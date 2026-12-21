package com.pmdb.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Plays the reverse proxy and the frontend for the API tests: the test session's cookie becomes the
 * {@code Authorization} header, and every request carries a matching CSRF cookie and header. A request that brings its
 * own {@code Authorization} header passes untouched ({@link SsoTokenTest} tests both by hand).
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TestProxyFilter extends OncePerRequestFilter {

	private static final String CSRF = "00000000-0000-0000-0000-000000000000";

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (request.getHeader(HttpHeaders.AUTHORIZATION) != null) {
			chain.doFilter(request, response);
			return;
		}
		Cookie[] sent = request.getCookies() == null ? new Cookie[0] : request.getCookies();
		Map<String, String> added = new HashMap<>(Map.of("X-XSRF-TOKEN", CSRF));
		Stream.of(sent)
			.filter(c -> c.getName().equals(AuthTestSupport.COOKIE))
			.findFirst()
			.ifPresent(c -> added.put(HttpHeaders.AUTHORIZATION, "Bearer " + c.getValue()));
		chain.doFilter(new HttpServletRequestWrapper(request) {
			@Override
			public String getHeader(String name) {
				return added.entrySet()
					.stream()
					.filter(e -> e.getKey().equalsIgnoreCase(name))
					.map(Map.Entry::getValue)
					.findFirst()
					.orElseGet(() -> super.getHeader(name));
			}

			@Override
			public Enumeration<String> getHeaders(String name) {
				return added.keySet().stream().anyMatch(name::equalsIgnoreCase)
						? Collections.enumeration(List.of(getHeader(name))) : super.getHeaders(name);
			}

			@Override
			public Cookie[] getCookies() {
				return Stream.concat(Stream.of(sent), Stream.of(new Cookie("XSRF-TOKEN", CSRF))).toArray(Cookie[]::new);
			}
		}, response);
	}

}
