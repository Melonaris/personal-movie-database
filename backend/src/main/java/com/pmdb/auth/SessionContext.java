package com.pmdb.auth;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Who is asking: a normal session (password A, sees only non-hidden data) or a full session (password B, sees
 * everything). Lives only on the server, in the security context of the request; nothing on the client carries it.
 * <p>
 * Controllers get it as a method parameter (see {@code SessionContextArgumentResolver}); every query that returns
 * entries, tags, genres or counts takes it as a required parameter.
 */
public record SessionContext(boolean fullAccess) {

	public static final SessionContext NORMAL = new SessionContext(false);

	public static final SessionContext FULL = new SessionContext(true);

	/** The context of the current request, if it is authenticated with a session. */
	public static Optional<SessionContext> current() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof SessionContext ctx) {
			return Optional.of(ctx);
		}
		return Optional.empty();
	}

	/** Whether hidden data must be filtered out. True whenever there is no full session (fail closed). */
	public static boolean currentIsRestricted() {
		return current().map(ctx -> !ctx.fullAccess()).orElse(true);
	}

}
