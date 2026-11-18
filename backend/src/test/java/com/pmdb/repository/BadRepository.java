package com.pmdb.repository;

import java.util.List;
import java.util.UUID;

/**
 * A repository method that filters hidden data on its own; only used by ArchitectureTest.theRulesCatchViolations,
 * never instantiated.
 */
public interface BadRepository {

	List<UUID> findLeaky(UUID entryId, boolean fullAccess);

}
