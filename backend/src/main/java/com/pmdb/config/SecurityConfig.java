package com.pmdb.config;

import com.pmdb.security.SessionAuthFilter;
import com.pmdb.service.AuthService;
import jakarta.servlet.DispatcherType;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * Security: no HTTP session, no form login, no basic auth. Authentication is the opaque session cookie only. Every
 * {@code /api} endpoint except login and logout needs a valid session, otherwise a bare 401. Everything outside
 * {@code /api} is the static Angular app (see {@code WebConfig}) and is public.
 * <p>
 * CSRF tokens are off: the session cookie is SameSite=Strict, so a cross-site request never carries it, and the API
 * only accepts JSON.
 * <p>
 * Security headers (step 16) go on every response, the built frontend and {@code /api} alike: {@link #CONTENT_SECURITY_POLICY},
 * {@code X-Frame-Options: DENY} and {@code Referrer-Policy: strict-origin-when-cross-origin}.
 */
@Configuration
public class SecurityConfig {

	/**
	 * The only origins the app may frame, in this order: the trailer overlay's YouTube no-cookie player (step 16) and
	 * Dailymotion's player (step 29, plan.md → Feature 21).
	 */
	public static final List<String> TRAILER_FRAME_ORIGINS = List.of("https://www.youtube-nocookie.com",
			"https://geo.dailymotion.com");

	/**
	 * Restricts frames, plugins and {@code <base>} only; scripts, styles, fonts and pictures load as before (a full CSP
	 * would need nonces for Angular's inline styles; plan.md → Feature 7).
	 */
	public static final String CONTENT_SECURITY_POLICY = "frame-src " + String.join(" ", TRAILER_FRAME_ORIGINS)
			+ "; frame-ancestors 'none'; object-src 'none'; base-uri 'self'";

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, AuthService auth) throws Exception {
		http.addFilterBefore(new SessionAuthFilter(auth), AnonymousAuthenticationFilter.class)
			.csrf(c -> c.disable())
			.formLogin(f -> f.disable())
			.httpBasic(b -> b.disable())
			.logout(l -> l.disable())
			.requestCache(r -> r.disable())
			.anonymous(a -> a.disable())
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			// step 16 (plan.md → Feature 7 "Security headers"), step 29: only the two trailer players (YouTube no-cookie,
			// Dailymotion) may be framed, nothing may frame the app, and only the origin goes out as referrer (the players
			// need it)
			.headers(h -> h.contentSecurityPolicy(c -> c.policyDirectives(CONTENT_SECURITY_POLICY))
				.frameOptions(f -> f.deny())
				.referrerPolicy(r -> r.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
			.exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
			.authorizeHttpRequests(a -> a.requestMatchers("/api/auth/login", "/api/auth/logout")
				.permitAll()
				// error dispatches of requests that already passed the checks (Boot's generic error body)
				.dispatcherTypeMatchers(DispatcherType.ERROR)
				.permitAll()
				.requestMatchers("/api/**")
				.authenticated()
				// the built Angular app (index.html, scripts, styles) must load before the login
				.anyRequest()
				.permitAll());
		return http.build();
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

}
