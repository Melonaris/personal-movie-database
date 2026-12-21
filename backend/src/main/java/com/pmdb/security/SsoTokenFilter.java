package com.pmdb.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The login: the reverse proxy sends the SSO service's signed token with every request ({@code Authorization: Bearer});
 * a valid one becomes the request's {@link SessionAuthentication}. Without one, or with one that is forged, expired or
 * meant for another app, the request stays unauthenticated and gets a 401.
 * <p>
 * Every authenticated answer also names the frontend build that belongs to the session ({@link #BUILD_HEADER}), so an
 * open page notices when the session changed and loads itself again.
 * <p>
 * Created by SecurityConfig, deliberately not a Spring bean, so it is not also registered as a plain servlet filter.
 */
public class SsoTokenFilter extends OncePerRequestFilter {

	public static final String BUILD_HEADER = "X-Build";

	/**
	 * Opaque ids of the two builds: random values that say nothing, so a page knows only its own. The same ones are in
	 * the frontend's {@code utils/build-id(.full).ts} (BuildIdTest keeps them equal).
	 */
	static final String NORMAL_BUILD_ID = "5c81e0d4";

	static final String FULL_BUILD_ID = "b27f963a";

	private static final Logger log = LoggerFactory.getLogger(SsoTokenFilter.class);

	private static final String BEARER = "Bearer ";

	private final JwtDecoder decoder;

	private final SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();

	public SsoTokenFilter(JwtDecoder decoder) {
		this.decoder = decoder;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		SessionAuthentication session = session(request.getHeader(HttpHeaders.AUTHORIZATION));
		if (session != null) {
			SecurityContext context = holder.createEmptyContext();
			context.setAuthentication(session);
			holder.setContext(context);
			response.setHeader(BUILD_HEADER, session.getPrincipal().fullAccess() ? FULL_BUILD_ID : NORMAL_BUILD_ID);
		}
		chain.doFilter(request, response);
	}

	private SessionAuthentication session(String authorization) {
		if (authorization == null || !authorization.startsWith(BEARER)) {
			return null;
		}
		try {
			return SsoToken.session(decoder.decode(authorization.substring(BEARER.length())));
		}
		catch (JwtException e) {
			// the reason only (expired, wrong audience, keys not reachable), never the token
			log.warn("Refused a login token: {}", e.getMessage());
			return null;
		}
	}

}
