package com.pmdb.config;

import com.pmdb.security.SessionContextArgumentResolver;
import java.io.IOException;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * MVC wiring: controllers get the request's {@code SessionContext} as a parameter, and the built Angular app (in
 * {@code classpath:/static/}, copied there by the Dockerfile) is served from the same origin as the API.
 * <p>
 * A path that is not a file falls back to {@code index.html}, so client-side routes (deep links such as
 * {@code /entries/<id>}) load the app. Two kinds of path never fall back: anything under {@code /api} (an unknown API
 * path keeps the bare 404) and anything with a file extension (a missing script is a 404, not an HTML page). Static
 * files are sent with {@code Cache-Control: no-cache} (revalidated with Last-Modified), so a rebuilt app is picked up
 * at once.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

	@Override
	public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
		resolvers.add(new SessionContextArgumentResolver());
	}

	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		registry.addResourceHandler("/**")
			.addResourceLocations("classpath:/static/")
			.setCacheControl(CacheControl.noCache())
			.resourceChain(true)
			.addResolver(new SpaFallbackResolver());
	}

	/** Returns the requested file, or {@code index.html} for a path that looks like a client-side route. */
	static final class SpaFallbackResolver extends PathResourceResolver {

		@Override
		protected Resource getResource(String resourcePath, Resource location) throws IOException {
			Resource file = resourcePath.isEmpty() ? null : super.getResource(resourcePath, location);
			if (file != null && file.isReadable() && !file.getFilename().isEmpty()) {
				return file;
			}
			if (resourcePath.equals("api") || resourcePath.startsWith("api/")
					|| resourcePath.substring(resourcePath.lastIndexOf('/') + 1).contains(".")) {
				return null;
			}
			Resource index = location.createRelative("index.html");
			return index.isReadable() ? index : null;
		}

	}

}
