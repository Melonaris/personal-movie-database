package com.pmdb.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * The state of the daily episode check of one series (step 35, plan.md → Feature 26), a row of {@code series_check}: it
 * exists once the series was checked, i.e. its episode counts were corrected. Internal: no field, never part of a
 * response or the export.
 */
@Entity
@Table(name = "series_check")
public class SeriesCheck {

	@Id
	@Column(name = "entry_id")
	private UUID entryId;

	@Column(nullable = false)
	private Instant checkedAt;

	/** The series has ended (or was canceled) and no episode with a date is left to come. */
	@Column(nullable = false)
	private boolean complete;

	/** Read-only association for queries that must join to the entry (the hidden filter). */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "entry_id", insertable = false, updatable = false)
	private Entry entry;

	protected SeriesCheck() {
	}

	public SeriesCheck(UUID entryId) {
		this.entryId = entryId;
	}

	public UUID getEntryId() {
		return entryId;
	}

	public Instant getCheckedAt() {
		return checkedAt;
	}

	public boolean isComplete() {
		return complete;
	}

	/** The series was checked now. */
	public void checked(Instant at, boolean complete) {
		this.checkedAt = at;
		this.complete = complete;
	}

}
