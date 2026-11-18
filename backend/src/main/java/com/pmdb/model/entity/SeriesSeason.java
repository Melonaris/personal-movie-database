package com.pmdb.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * One season of a series with its episode count. seasonCount and totalEpisodes are computed from these rows.
 * <p>
 * The id is assigned (entry id + season number), so the entity is {@link Persistable}: a new instance is new until it
 * is persisted or loaded, and Spring Data's {@code save} persists it instead of merging it (review R13).
 */
@Entity
@Table(name = "series_season")
@IdClass(SeriesSeason.Key.class)
public class SeriesSeason implements Persistable<SeriesSeason.Key> {

	@Id
	@Column(name = "entry_id")
	private UUID entryId;

	@Id
	@Column(name = "season_number")
	private int seasonNumber;

	@Column(nullable = false)
	private int episodeCount;

	/** Read-only association for queries that must join to the entry (e.g. for the hidden filter). */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "entry_id", insertable = false, updatable = false)
	private Entry entry;

	@Transient
	private boolean isNew = true;

	protected SeriesSeason() {
	}

	@PostLoad
	@PostPersist
	void markNotNew() {
		this.isNew = false;
	}

	@Override
	public Key getId() {
		return new Key(entryId, seasonNumber);
	}

	@Override
	public boolean isNew() {
		return isNew;
	}

	public SeriesSeason(UUID entryId, int seasonNumber, int episodeCount) {
		this.entryId = entryId;
		this.seasonNumber = seasonNumber;
		this.episodeCount = episodeCount;
	}

	public UUID getEntryId() {
		return entryId;
	}

	public int getSeasonNumber() {
		return seasonNumber;
	}

	public int getEpisodeCount() {
		return episodeCount;
	}

	public void setEpisodeCount(int episodeCount) {
		this.episodeCount = episodeCount;
	}

	public Entry getEntry() {
		return entry;
	}

	public static class Key implements Serializable {

		private UUID entryId;

		private int seasonNumber;

		public Key() {
		}

		public Key(UUID entryId, int seasonNumber) {
			this.entryId = entryId;
			this.seasonNumber = seasonNumber;
		}

		@Override
		public boolean equals(Object o) {
			return o instanceof Key k && seasonNumber == k.seasonNumber && Objects.equals(entryId, k.entryId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(entryId, seasonNumber);
		}

	}

}
