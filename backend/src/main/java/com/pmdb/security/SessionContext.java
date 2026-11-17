package com.pmdb.security;

/**
 * Who is asking: a normal session (password A, sees only non-hidden data) or a full session (password B, sees
 * everything). Lives only on the server, in the security context of the request; nothing on the client carries it.
 * <p>
 * Controllers get it as a method parameter (see {@code SessionContextArgumentResolver}) and pass it explicitly to every
 * service and repository call that returns entries, tags, genres or counts. There is no static lookup.
 */
public record SessionContext(boolean fullAccess) {

	public static final SessionContext NORMAL = new SessionContext(false);

	public static final SessionContext FULL = new SessionContext(true);

}
