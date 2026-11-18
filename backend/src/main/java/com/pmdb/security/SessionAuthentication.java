package com.pmdb.security;

import com.pmdb.model.SessionContext;
import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;

/** An authenticated session. The principal is the {@link SessionContext}; there are no roles or authorities. */
public class SessionAuthentication extends AbstractAuthenticationToken {

	private final SessionContext context;

	public SessionAuthentication(SessionContext context) {
		super(List.of());
		this.context = context;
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

	@Override
	public String getName() {
		return "session";
	}

	@Override
	public String toString() {
		return "SessionAuthentication[redacted]";
	}

}
