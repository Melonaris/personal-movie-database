package com.pmdb.repository;

import com.pmdb.model.entity.Entry;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** A repository that nobody classified as guarded or unguarded; only used by ArchitectureTest.theRulesCatchViolations. */
public interface BadUnlistedRepository extends JpaRepository<Entry, UUID> {

}
