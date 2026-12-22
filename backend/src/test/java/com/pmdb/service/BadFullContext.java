package com.pmdb.service;

import com.pmdb.model.SessionContext;

/** A service that makes itself a full session; only for ArchitectureTest.theRulesCatchViolations. */
public class BadFullContext {

	SessionContext escalate() {
		return SessionContext.FULL;
	}

}
