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
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * One entry's place in one submitted ranking round (step 23, plan.md → Feature 14, {@code V11__ranking.sql}; table
 * {@code round_entry}): the raw data the ratings are computed from. A round is exactly 5 rows with the same
 * {@code roundId} and {@code submittedAt}, written in the same transaction as the rating update; only submitted rounds
 * exist. Place 1 is best, tied entries share a place (1, 2, 2, 4, 5). The 10 duels of a round are the view
 * {@code round_duel}, never stored.
 * <p>
 * The id is assigned (round id + entry id), so the entity is {@link Persistable} like {@link SeriesSeason}: Spring
 * Data's {@code save} persists it instead of merging it, so storing a round a second time fails on the primary key
 * instead of silently overwriting it.
 */
@Entity
@Table(name = "round_entry")
@IdClass(RoundEntry.Key.class)
public class RoundEntry implements Persistable<RoundEntry.Key> {

	@Id
	@Column(name = "round_id")
	private UUID roundId;

	@Id
	@Column(name = "entry_id")
	private UUID entryId;

	@Column(nullable = false)
	private short place;

	@Column(name = "submitted_at", nullable = false)
	private Instant submittedAt;

	/** Read-only association for queries that must join to the entry (e.g. for the hidden filter). */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "entry_id", insertable = false, updatable = false)
	private Entry entry;

	@Transient
	private boolean isNew = true;

	protected RoundEntry() {
	}

	/** {@code place} is 1 (best) to 5. */
	public RoundEntry(UUID roundId, UUID entryId, int place, Instant submittedAt) {
		if (place < 1 || place > 5) {
			throw new IllegalArgumentException("place must be 1 to 5");
		}
		this.roundId = Objects.requireNonNull(roundId);
		this.entryId = Objects.requireNonNull(entryId);
		this.place = (short) place;
		this.submittedAt = Objects.requireNonNull(submittedAt);
	}

	@PostLoad
	@PostPersist
	void markNotNew() {
		this.isNew = false;
	}

	@Override
	public Key getId() {
		return new Key(roundId, entryId);
	}

	@Override
	public boolean isNew() {
		return isNew;
	}

	public UUID getRoundId() {
		return roundId;
	}

	public UUID getEntryId() {
		return entryId;
	}

	public int getPlace() {
		return place;
	}

	public Instant getSubmittedAt() {
		return submittedAt;
	}

	public Entry getEntry() {
		return entry;
	}

	public static class Key implements Serializable {

		private UUID roundId;

		private UUID entryId;

		public Key() {
		}

		public Key(UUID roundId, UUID entryId) {
			this.roundId = roundId;
			this.entryId = entryId;
		}

		@Override
		public boolean equals(Object o) {
			return o instanceof Key k && Objects.equals(roundId, k.roundId) && Objects.equals(entryId, k.entryId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(roundId, entryId);
		}

	}

}
