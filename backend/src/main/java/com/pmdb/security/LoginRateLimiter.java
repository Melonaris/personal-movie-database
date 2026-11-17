package com.pmdb.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Simple in-memory login rate limit (the app runs on one PC): at most {@code maxFailures} failed logins per client
 * address within {@code window}. While a client is blocked, its attempts are refused without checking the password.
 * A successful login clears the client's failures.
 */
@Component
public class LoginRateLimiter {

	private final int maxFailures;

	private final Duration window;

	private final Clock clock;

	private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

	@Autowired
	public LoginRateLimiter(@Value("${app.auth.login-max-failures:5}") int maxFailures,
			@Value("${app.auth.login-failure-window:1m}") Duration window, Clock clock) {
		this.maxFailures = maxFailures;
		this.window = window;
		this.clock = clock;
	}

	/** Whether the client may try to log in now. */
	public boolean allowed(String client) {
		Deque<Instant> list = failures.get(client);
		if (list == null) {
			return true;
		}
		synchronized (list) {
			prune(list);
			return list.size() < maxFailures;
		}
	}

	public void recordFailure(String client) {
		Deque<Instant> list = failures.computeIfAbsent(client, k -> new ArrayDeque<>());
		synchronized (list) {
			prune(list);
			list.addLast(clock.instant());
		}
	}

	public void recordSuccess(String client) {
		failures.remove(client);
	}

	/** Forgets all failures (for tests). */
	public void reset() {
		failures.clear();
	}

	private void prune(Deque<Instant> list) {
		Instant cutoff = clock.instant().minus(window);
		while (!list.isEmpty() && !list.peekFirst().isAfter(cutoff)) {
			list.removeFirst();
		}
	}

}
