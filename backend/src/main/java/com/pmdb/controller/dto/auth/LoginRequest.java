package com.pmdb.controller.dto.auth;

/** {@code POST /api/auth/login} body. Never logged. */
public record LoginRequest(String password) {

	@Override
	public String toString() {
		return "LoginRequest[redacted]";
	}

}
