package com.pmdb.security;

import com.pmdb.repository.EntryRepository;

/** A security class that depends on a repository; only used by ArchitectureTest.theRulesCatchViolations, never instantiated. */
@SuppressWarnings("unused")
public class BadSecurity {

	EntryRepository entries;

}
