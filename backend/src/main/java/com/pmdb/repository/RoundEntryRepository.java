package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.RoundEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * The rows of submitted ranking rounds (step 23, plan.md → Feature 14). Guarded like the watch data: a round names
 * entries, hidden ones included, so outside this package it is only written ({@code save}, {@code flush}) or read
 * through methods that take a {@link SessionContext} (ArchitectureTest). Reads come with the steps that need them (the
 * export's whole rounds of exported entries, step 23.6); a permanently deleted entry takes its rows with it
 * ({@code ON DELETE CASCADE}).
 */
public interface RoundEntryRepository
		extends JpaRepository<RoundEntry, RoundEntry.Key>, JpaSpecificationExecutor<RoundEntry> {

}
