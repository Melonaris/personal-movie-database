package com.pmdb.security;

import com.pmdb.model.SessionContext;
import com.pmdb.service.AuthService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Reads the session cookie, looks up the SHA-256 of the token and, if the session exists and has not expired, puts a
 * {@link SessionContext} into the security context. Otherwise the request stays unauthenticated and protected
 * endpoints answer 401.
 * <p>
 * Created by SecurityConfig, deliberately not a Spring bean, so it is not also registered as a plain servlet filter.
 */
public class SessionAuthFilter extends OncePerRequestFilter {

	private final AuthService auth;

	private final SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();

	public SessionAuthFilter(AuthService auth) {
		this.auth = auth;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		SessionCookie.read(request).flatMap(auth::find).ifPresent(session -> {
			SecurityContext context = holder.createEmptyContext();
			context.setAuthentication(new SessionAuthentication(new SessionContext(session.isFullAccess())));
			holder.setContext(context);
		});
		chain.doFilter(request, response);
	}

}
