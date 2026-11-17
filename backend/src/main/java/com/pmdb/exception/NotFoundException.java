package com.pmdb.exception;

/**
 * Answered as a bare 404. Used for anything the session can't see: a nonexistent id and a hidden entry in normal mode
 * get exactly the same response (never 403).
 */
public class NotFoundException extends RuntimeException {

	public NotFoundException() {
		super("not found", null, false, false);
	}

}
