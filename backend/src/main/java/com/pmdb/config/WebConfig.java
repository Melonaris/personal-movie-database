package com.pmdb.config;

import com.pmdb.security.CurrentSession;
import com.pmdb.security.FullAccessHandlerMapping;
import com.pmdb.security.SessionContextArgumentResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.channels.ReadableByteChannel;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.web.accept.ContentNegotiationManager;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.HttpResource;
import org.springframework.web.servlet.resource.PathResourceResolver;
import org.springframework.web.servlet.resource.ResourceResolver;
import org.springframework.web.servlet.resource.ResourceResolverChain;

/**
 * MVC wiring: controllers get the request's {@code SessionContext} as a parameter, the full-only controllers have their
 * own handler mapping, and the two builds of the Angular app are served from the same origin as the API
 * (docs/architecture.md → "Normal and full build").
 * <p>
 * The builds are on the classpath at {@code frontend/normal/} and {@code frontend/full/} (the Dockerfile copies them
 * there; not in git; the test classpath has stand-ins). Everyone uses the same URLs: a full session gets the full
 * build, a normal session the normal build (without a session nothing is served, SecurityConfig). So a normal
 * session's request for a file only the full build has is looked up in the normal build and answers exactly like an unknown
 * path.
 * <p>
 * A path that is not a file falls back to that build's {@code index.html}, so client-side routes (deep links such as
 * {@code /entries/<id>}) load the app. Two kinds of path never fall back: anything under {@code /api} (an unknown API
 * path keeps the bare 404) and anything with a file extension (a missing script is a 404, not an HTML page).
 * <p>
 * Caching: {@code index.html} and every response of a full session are {@code no-store}, so the build is picked on
 * every page load and nothing of the full build is kept by a browser or proxy; the normal build's hashed files are
 * immutable (the same bytes for everyone); anything else is {@code no-cache}. The resolver chain has no resolution
 * cache: Spring's caching resolver keys by path only and would hand one session's {@code index.html} to the next.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

	static final String NORMAL_BUILD = "frontend/normal/";

	static final String FULL_BUILD = "frontend/full/";

	@Override
	public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
		resolvers.add(new SessionContextArgumentResolver());
	}

	/**
	 * The {@code @FullAccessOnly} controllers, for full sessions only (docs/architecture.md → "Normal and full build",
	 * API surface): after the normal mapping (order 0), before the frontend files.
	 */
	@Bean
	FullAccessHandlerMapping fullAccessHandlerMapping(
			@Qualifier("mvcContentNegotiationManager") ContentNegotiationManager contentNegotiation) {
		FullAccessHandlerMapping mapping = new FullAccessHandlerMapping();
		mapping.setOrder(1);
		mapping.setContentNegotiationManager(contentNegotiation);
		return mapping;
	}

	/** The root has no path for the resource handler to resolve: it is {@code index.html} of the session's build. */
	@Override
	public void addViewControllers(ViewControllerRegistry registry) {
		registry.addViewController("/").setViewName("forward:/index.html");
	}

	@Override
	public void addResourceHandlers(ResourceHandlerRegistry registry) {
		// the locations are declared for the handler; FrontendBuildResolver picks one of them per request
		registry.addResourceHandler("/**")
			.addResourceLocations("classpath:/" + NORMAL_BUILD, "classpath:/" + FULL_BUILD)
			.resourceChain(false)
			.addResolver(new FrontendBuildResolver(new ClassPathResource(NORMAL_BUILD), new ClassPathResource(FULL_BUILD)));
	}

	/** Resolves a path in the build of the request's session and sets the file's {@code Cache-Control}. */
	static final class FrontendBuildResolver implements ResourceResolver {

		/** Angular's hashed output names: {@code main-<hash>.js}, {@code chunk-<hash>.js}, {@code styles-<hash>.css}. */
		private static final Pattern HASHED = Pattern.compile("[a-z]+-[A-Za-z0-9_-]{8}\\.(?:js|css)");

		private final List<Resource> normal;

		private final List<Resource> full;

		private final SpaFallbackResolver files = new SpaFallbackResolver();

		FrontendBuildResolver(Resource normal, Resource full) {
			this.normal = List.of(normal);
			this.full = List.of(full);
		}

		@Override
		public Resource resolveResource(HttpServletRequest request, String requestPath,
				List<? extends Resource> locations, ResourceResolverChain chain) {
			boolean fullSession = CurrentSession.isFull();
			Resource file = files.resolveResource(request, requestPath, fullSession ? full : normal, chain);
			return file == null ? null : new FrontendFile(file, cacheControl(file.getFilename(), fullSession));
		}

		@Override
		public String resolveUrlPath(String resourcePath, List<? extends Resource> locations,
				ResourceResolverChain chain) {
			// the app links its files itself; nothing in the backend builds URLs to them
			return null;
		}

		static String cacheControl(String filename, boolean fullSession) {
			if (fullSession || "index.html".equals(filename)) {
				return "no-store";
			}
			return HASHED.matcher(filename).matches() ? "max-age=31536000, immutable" : "no-cache";
		}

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

	/** A resolved file plus the response headers it is served with ({@link HttpResource}). */
	static final class FrontendFile implements HttpResource {

		private final Resource file;

		private final HttpHeaders headers = new HttpHeaders();

		FrontendFile(Resource file, String cacheControl) {
			this.file = file;
			this.headers.setCacheControl(cacheControl);
		}

		@Override
		public HttpHeaders getResponseHeaders() {
			return headers;
		}

		@Override
		public InputStream getInputStream() throws IOException {
			return file.getInputStream();
		}

		@Override
		public boolean exists() {
			return file.exists();
		}

		@Override
		public boolean isReadable() {
			return file.isReadable();
		}

		@Override
		public boolean isOpen() {
			return file.isOpen();
		}

		@Override
		public boolean isFile() {
			return file.isFile();
		}

		@Override
		public URL getURL() throws IOException {
			return file.getURL();
		}

		@Override
		public URI getURI() throws IOException {
			return file.getURI();
		}

		@Override
		public File getFile() throws IOException {
			return file.getFile();
		}

		@Override
		public ReadableByteChannel readableChannel() throws IOException {
			return file.readableChannel();
		}

		@Override
		public long contentLength() throws IOException {
			return file.contentLength();
		}

		@Override
		public long lastModified() throws IOException {
			return file.lastModified();
		}

		@Override
		public Resource createRelative(String relativePath) throws IOException {
			return file.createRelative(relativePath);
		}

		@Override
		public String getFilename() {
			return file.getFilename();
		}

		@Override
		public String getDescription() {
			return file.getDescription();
		}

	}

}
