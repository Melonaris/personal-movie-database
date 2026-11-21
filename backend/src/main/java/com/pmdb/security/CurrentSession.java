package com.pmdb.security;

import com.pmdb.model.SessionContext;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * The session of the request being handled, as {@link SessionAuthFilter} put it into the security context.
 * <p>
 * Controllers get it as a method parameter ({@link SessionContextArgumentResolver}) and pass it on explicitly; this
 * lookup is only for the code that handles a request before or instead of a controller method and returns no data:
 * choosing which frontend build to serve ({@code WebConfig}) and which handler mapping may answer
 * ({@link FullAccessHandlerMapping}).
 */
public final class CurrentSession {

	private CurrentSession() {
	}

	/** The request's session, or empty without a valid one. */
	public static Optional<SessionContext> get() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof SessionContext ctx) {
			return Optional.of(ctx);
		}
		return Optional.empty();
	}

	/** Whether the request has a full session (no session and a normal session are both "not full"). */
	public static boolean isFull() {
		return get().map(SessionContext::fullAccess).orElse(false);
	}

}
