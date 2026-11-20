package com.pmdb.security;

import com.pmdb.model.SessionContext;
import org.springframework.core.MethodParameter;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Lets controller methods declare a {@link SessionContext} parameter: the one {@link SessionAuthFilter} put into the
 * security context. Without a session the request fails as unauthenticated (401), never with a default context.
 */
public class SessionContextArgumentResolver implements HandlerMethodArgumentResolver {

	@Override
	public boolean supportsParameter(MethodParameter parameter) {
		return parameter.getParameterType() == SessionContext.class;
	}

	@Override
	public SessionContext resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
			NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
		return CurrentSession.get().orElseThrow(() -> new AuthenticationCredentialsNotFoundException("no session"));
	}

}
