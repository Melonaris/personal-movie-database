package com.pmdb.controller.mapper;

import com.pmdb.exception.FieldValidationException;

/**
 * Reads the raw {@code hidden} value of a request. The mappers call it for full sessions only; a normal session's
 * value is never looked at, so any value is ignored there exactly like an unknown property.
 */
final class HiddenFlag {

	private HiddenFlag() {
	}

	/** {@code null} = leave as is; anything but a boolean is a 400. */
	static Boolean parse(Object raw) {
		if (raw == null || raw instanceof Boolean) {
			return (Boolean) raw;
		}
		throw new FieldValidationException("hidden", "Hidden must be true or false");
	}

}
