package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CollectionChild;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * The sub-collection links (step 28, plan.md → Feature 20). Guarded: a link names collections normal mode may not see,
 * so outside this package it is only written ({@code save}, {@code flush}) or read and removed through methods that
 * take a {@link SessionContext} (ArchitectureTest). A deleted collection takes its links with it
 * ({@code ON DELETE CASCADE}). The session methods come with the service (step 28.2).
 */
public interface CollectionChildRepository
		extends JpaRepository<CollectionChild, CollectionChild.Key>, JpaSpecificationExecutor<CollectionChild> {

}
