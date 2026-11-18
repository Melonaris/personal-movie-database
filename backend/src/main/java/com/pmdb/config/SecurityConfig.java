package com.pmdb.config;

import com.pmdb.security.SessionAuthFilter;
import com.pmdb.service.AuthService;
import jakarta.servlet.DispatcherType;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * Security: no HTTP session, no form login, no basic auth. Authentication is the opaque session cookie only. Every
 * {@code /api} endpoint except login and logout needs a valid session, otherwise a bare 401. Everything outside
 * {@code /api} is the static Angular app (see {@code WebConfig}) and is public.
 * <p>
 * CSRF tokens are off: the session cookie is SameSite=Strict, so a cross-site request never carries it, and the API
 * only accepts JSON.
 */
@Configuration
@EnableScheduling
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, AuthService login) throws Exception {
		http.addFilterBefore(new SessionAuthFilter(login), AnonymousAuthenticationFilter.class)
			.csrf(c -> c.disable())
			.formLogin(f -> f.disable())
			.httpBasic(b -> b.disable())
			.logout(l -> l.disable())
			.requestCache(r -> r.disable())
			.anonymous(a -> a.disable())
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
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

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

}
