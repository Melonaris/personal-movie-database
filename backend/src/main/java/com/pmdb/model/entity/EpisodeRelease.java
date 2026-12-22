package com.pmdb.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Episodes of one season that came out (step 35, plan.md → Feature 26), a row of {@code episode_release}: written with
 * the raised episode count, kept until the notification service took its message ({@code sentAt}). Internal: no field,
 * never part of a response or the export.
 */
@Entity
@Table(name = "episode_release")
public class EpisodeRelease {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "entry_id", nullable = false, updatable = false)
	private Entry entry;

	@Column(nullable = false, updatable = false)
	private int seasonNumber;

	@Column(nullable = false, updatable = false)
	private int firstEpisode;

	@Column(nullable = false, updatable = false)
	private int lastEpisode;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	private Instant sentAt;

	protected EpisodeRelease() {
	}

	public EpisodeRelease(Entry entry, int seasonNumber, int firstEpisode, int lastEpisode, Instant createdAt) {
		this.entry = entry;
		this.seasonNumber = seasonNumber;
		this.firstEpisode = firstEpisode;
		this.lastEpisode = lastEpisode;
		this.createdAt = createdAt;
	}

	public UUID getId() {
		return id;
	}

	public Entry getEntry() {
		return entry;
	}

	public int getSeasonNumber() {
		return seasonNumber;
	}

	public int getFirstEpisode() {
		return firstEpisode;
	}

	public int getLastEpisode() {
		return lastEpisode;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getSentAt() {
		return sentAt;
	}

	public void setSentAt(Instant sentAt) {
		this.sentAt = sentAt;
	}

}
