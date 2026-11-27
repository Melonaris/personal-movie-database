package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CollectionMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * The member entries of collections (step 28, plan.md → Feature 20). Guarded like the watch data: a membership names
 * an entry, hidden ones included, so outside this package it is only written ({@code save}, {@code flush}) or read and
 * removed through methods that take a {@link SessionContext} (ArchitectureTest). A permanently deleted entry or a
 * deleted collection takes its rows with it ({@code ON DELETE CASCADE}). The session methods come with the service
 * (steps 28.2 and 28.3).
 */
public interface CollectionMemberRepository
		extends JpaRepository<CollectionMember, CollectionMember.Key>, JpaSpecificationExecutor<CollectionMember> {

}
