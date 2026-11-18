package com.pmdb.model;

import com.pmdb.service.SearchService;

/** A model class that depends on a layer; only used by ArchitectureTest.theRulesCatchViolations, never instantiated. */
@SuppressWarnings("unused")
public class BadModel {

	SearchService service;

}
