package com.pmdb.security;

import com.nimbusds.jose.jwk.JWKSet;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.HtmlUtils;

/**
 * Does in front of the demo what the reverse proxy and the SSO service do in front of the real app (demo build only;
 * docs/architecture.md → "Demo build"): the login page ({@code /dev/login}), the two form posts {@code /_sso/logout} and
 * {@code /_sso/leave-full}, the public key ({@code /dev/jwks.json}), and a fresh token on every request of a logged-in
 * browser. A page opened without a session leads to the login page; anything else goes on without a token and gets the
 * app's own 401. Behind the real proxy {@code /dev/} and {@code /_sso/} never reach an app.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class DemoSsoFilter extends OncePerRequestFilter {

	static final String COOKIE = "demo_session";

	private static final String LOGIN = "/dev/login";

	private final DemoSso sso;

	public DemoSsoFilter(DemoSso sso) {
		this.sso = sso;
	}

	/** Ends the request's session as if it had run out (the Demo menu's "Expire session"). */
	public void expire(HttpServletRequest request) {
		sessionId(request).ifPresent(sso::end);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Optional<String> session = sessionId(request);
		switch (request.getMethod() + " " + request.getRequestURI()) {
			case "GET /dev/jwks.json" -> {
				response.setContentType(MediaType.APPLICATION_JSON_VALUE);
				response.getWriter().write(new JWKSet(sso.publicKey()).toString());
			}
			case "GET /dev/login" -> loginPage(response, 200, "", request.getParameter("rd"));
			case "POST /dev/login" -> login(request, response);
			case "POST /_sso/logout" -> {
				session.ifPresent(sso::end);
				redirect(response, loginUrl(cameFrom(request)));
			}
			case "POST /_sso/leave-full" -> {
				session.ifPresent(sso::leaveFull);
				redirect(response, cameFrom(request));
			}
			default -> app(session.flatMap(sso::token), request, response, chain);
		}
	}

	private void app(Optional<String> token, HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (token.isPresent()) {
			chain.doFilter(new WithToken(request, "Bearer " + token.get()), response);
			return;
		}
		String accept = request.getHeader(HttpHeaders.ACCEPT);
		boolean page = request.getMethod().equals("GET") && !request.getRequestURI().startsWith("/api/") && accept != null
				&& accept.contains(MediaType.TEXT_HTML_VALUE);
		if (page && request.getHeader(HttpHeaders.AUTHORIZATION) == null) {
			String query = request.getQueryString();
			redirect(response, loginUrl(request.getRequestURI() + (query == null ? "" : "?" + query)));
			return;
		}
		chain.doFilter(request, response);
	}

	private void login(HttpServletRequest request, HttpServletResponse response) throws IOException {
		String back = request.getParameter("rd");
		Optional<String> id = sso.login(request.getParameter("password"));
		if (id.isEmpty()) {
			loginPage(response, 401, "Wrong password.", back);
			return;
		}
		response.addHeader(HttpHeaders.SET_COOKIE,
				ResponseCookie.from(COOKIE, id.get()).path("/").httpOnly(true).sameSite("Lax").build().toString());
		redirect(response, local(back));
	}

	private static void loginPage(HttpServletResponse response, int status, String error, String back) throws IOException {
		String page = new ClassPathResource("demo/login.html").getContentAsString(StandardCharsets.UTF_8);
		response.setStatus(status);
		response.setContentType("text/html;charset=UTF-8");
		response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
		response.getWriter().write(page.replace("{{error}}", error).replace("{{rd}}", HtmlUtils.htmlEscape(local(back))));
	}

	private static String loginUrl(String back) {
		return LOGIN + "?rd=" + URLEncoder.encode(back, StandardCharsets.UTF_8);
	}

	/** The page the form was posted from. */
	private static String cameFrom(HttpServletRequest request) {
		String referer = request.getHeader(HttpHeaders.REFERER);
		try {
			return referer == null ? "/" : local(URI.create(referer).getRawPath());
		}
		catch (IllegalArgumentException e) {
			return "/";
		}
	}

	/** Only a path of this site; anything else is the start page. */
	private static String local(String path) {
		return path != null && path.matches("/(?![/\\\\])[^\\r\\n]*") && !path.startsWith(LOGIN) ? path : "/";
	}

	private static void redirect(HttpServletResponse response, String to) {
		response.setStatus(HttpServletResponse.SC_SEE_OTHER);
		response.setHeader(HttpHeaders.LOCATION, to);
	}

	private static Optional<String> sessionId(HttpServletRequest request) {
		return Stream.ofNullable(request.getCookies())
			.flatMap(Stream::of)
			.filter(c -> c.getName().equals(COOKIE))
			.map(Cookie::getValue)
			.findFirst();
	}

	/** The request with the token, as the reverse proxy sends it. */
	private static final class WithToken extends HttpServletRequestWrapper {

		private final String authorization;

		WithToken(HttpServletRequest request, String authorization) {
			super(request);
			this.authorization = authorization;
		}

		@Override
		public String getHeader(String name) {
			return HttpHeaders.AUTHORIZATION.equalsIgnoreCase(name) ? authorization : super.getHeader(name);
		}

		@Override
		public Enumeration<String> getHeaders(String name) {
			return HttpHeaders.AUTHORIZATION.equalsIgnoreCase(name) ? Collections.enumeration(List.of(authorization))
					: super.getHeaders(name);
		}

	}

}
