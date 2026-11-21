package com.pmdb.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * The handler mapping of the {@link FullAccessOnly} controllers: it answers full sessions only. For any other request
 * it has no handler at all, not even a "wrong method" partial match, so the request goes on exactly like one to an
 * unknown path. The normal {@code RequestMappingHandlerMapping} only knows {@code @Controller} beans, so it never sees
 * these endpoints either. Registered by {@code WebConfig}, after the normal mapping and before the frontend files.
 */
public class FullAccessHandlerMapping extends RequestMappingHandlerMapping {

	@Override
	protected boolean isHandler(Class<?> beanType) {
		return AnnotatedElementUtils.hasAnnotation(beanType, FullAccessOnly.class);
	}

	@Override
	protected HandlerMethod getHandlerInternal(HttpServletRequest request) throws Exception {
		return CurrentSession.isFull() ? super.getHandlerInternal(request) : null;
	}

}
