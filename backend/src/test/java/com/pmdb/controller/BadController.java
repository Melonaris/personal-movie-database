package com.pmdb.controller;

import tools.jackson.databind.JsonNode;

/** A controller that breaks the JsonNode rule; only used by ArchitectureTest.theRulesCatchViolations, never instantiated. */
@SuppressWarnings("unused")
public class BadController {

	JsonNode raw(JsonNode body) {
		return body;
	}

}
