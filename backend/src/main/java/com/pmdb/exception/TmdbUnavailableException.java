package com.pmdb.exception;

/**
 * TMDB can't be used right now: no API key configured, the key was rejected, or TMDB is not reachable. Answered as
 * 503 {@code {"errors": {"tmdb": message}}}; the message never contains the key or the request URL.
 */
public class TmdbUnavailableException extends RuntimeException {

	public TmdbUnavailableException(String message) {
		super(message);
	}

}
