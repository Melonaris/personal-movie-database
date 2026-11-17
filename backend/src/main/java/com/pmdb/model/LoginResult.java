package com.pmdb.model;

/**
 * The outcome of a login attempt. Says nothing about which password was used.
 *
 * @param outcome what happened
 * @param token the new session token on success, otherwise null. Never log it.
 */
public record LoginResult(Outcome outcome, String token) {

	public enum Outcome {
		SUCCESS, WRONG_PASSWORD, RATE_LIMITED
	}

	public static LoginResult success(String token) {
		return new LoginResult(Outcome.SUCCESS, token);
	}

	public static final LoginResult WRONG_PASSWORD = new LoginResult(Outcome.WRONG_PASSWORD, null);

	public static final LoginResult RATE_LIMITED = new LoginResult(Outcome.RATE_LIMITED, null);

	@Override
	public String toString() {
		return "LoginResult[" + outcome + "]";
	}

}
