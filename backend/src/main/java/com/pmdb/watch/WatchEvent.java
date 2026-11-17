package com.pmdb.watch;

import com.pmdb.entry.Entry;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/** One viewing of a movie. Rewatches are more rows. "Last watched" = max(watchedOn). */
@Entity
@Table(name = "watch_event")
public class WatchEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "entry_id", nullable = false)
	private Entry entry;

	@Column(nullable = false)
	private LocalDate watchedOn;

	private String note;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	protected WatchEvent() {
	}

	public WatchEvent(Entry entry, LocalDate watchedOn, String note) {
		this.entry = entry;
		this.watchedOn = watchedOn;
		this.note = note;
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

	public LocalDate getWatchedOn() {
		return watchedOn;
	}

	public void setWatchedOn(LocalDate watchedOn) {
		this.watchedOn = watchedOn;
	}

	public String getNote() {
		return note;
	}

	public void setNote(String note) {
		this.note = note;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
