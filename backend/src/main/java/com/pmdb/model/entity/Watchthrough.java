package com.pmdb.model.entity;

import com.pmdb.model.enums.WatchthroughStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One pass through a series. At most one IN_PROGRESS row per entry (partial unique index). */
@Entity
@Table(name = "watchthrough")
public class Watchthrough {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "entry_id", nullable = false)
	private Entry entry;

	private LocalDate startedOn;

	private LocalDate finishedOn;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private WatchthroughStatus status;

	private Integer currentSeason;

	private Integer currentEpisode;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	protected Watchthrough() {
	}

	public Watchthrough(Entry entry, LocalDate startedOn) {
		this.entry = entry;
		this.startedOn = startedOn;
		this.status = WatchthroughStatus.IN_PROGRESS;
	}

	@PrePersist
	void onCreate() {
		if (createdAt == null) {
			createdAt = Instant.now();
		}
	}

	public UUID getId() {
		return id;
	}

	public Entry getEntry() {
		return entry;
	}

	public LocalDate getStartedOn() {
		return startedOn;
	}

	public void setStartedOn(LocalDate startedOn) {
		this.startedOn = startedOn;
	}

	public LocalDate getFinishedOn() {
		return finishedOn;
	}

	public void setFinishedOn(LocalDate finishedOn) {
		this.finishedOn = finishedOn;
	}

	public WatchthroughStatus getStatus() {
		return status;
	}

	public void setStatus(WatchthroughStatus status) {
		this.status = status;
	}

	public Integer getCurrentSeason() {
		return currentSeason;
	}

	public void setCurrentSeason(Integer currentSeason) {
		this.currentSeason = currentSeason;
	}

	public Integer getCurrentEpisode() {
		return currentEpisode;
	}

	public void setCurrentEpisode(Integer currentEpisode) {
		this.currentEpisode = currentEpisode;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
