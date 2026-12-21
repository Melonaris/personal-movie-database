package com.pmdb.security;

import com.pmdb.model.SessionContext;
import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;

/** An authenticated session. The principal is the {@link SessionContext}; there are no roles or authorities. */
public class SessionAuthentication extends AbstractAuthenticationToken {

	private final SessionContext context;

	private final String sessionKey;

	public SessionAuthentication(SessionContext context, String sessionKey) {
		super(List.of());
		this.context = context;
		this.sessionKey = sessionKey;
		setAuthenticated(true);
	}

	@Override
	public Object getCredentials() {
		return null;
	}

	@Override
	public SessionContext getPrincipal() {
		return context;
	}

	/** Tells this session and mode apart from every other, the same for all its requests. Never sent or logged. */
	public String getSessionKey() {
		return sessionKey;
	}

	@Override
	public String getName() {
		return "session";
	}

	@Override
	public String toString() {
		return "SessionAuthentication[redacted]";
	}

}
