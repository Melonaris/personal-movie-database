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
 * One member entry of a collection (step 28, plan.md → Feature 20; table {@code collection_entry}). No position: the
 * order is by title. A trashed entry keeps its memberships (like its tags) but is not shown, counted or within
 * anything; a permanently deleted entry or a deleted collection takes the row with it ({@code ON DELETE CASCADE}).
 * <p>
 * The id is assigned (collection id + entry id), so the entity is {@link Persistable} like {@link RoundEntry}.
 */
@Entity
@Table(name = "collection_entry")
@IdClass(CollectionMember.Key.class)
public class CollectionMember implements Persistable<CollectionMember.Key> {

	@Id
	@Column(name = "collection_id")
	private UUID collectionId;

	@Id
	@Column(name = "entry_id")
	private UUID entryId;

	/** Read-only association for queries that must look at the collection. */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "collection_id", insertable = false, updatable = false)
	private EntryCollection collection;

	/** Read-only association for queries that must join to the entry (the hidden filter, the trash). */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "entry_id", insertable = false, updatable = false)
	private Entry entry;

	@Transient
	private boolean isNew = true;

	protected CollectionMember() {
	}

	public CollectionMember(UUID collectionId, UUID entryId) {
		this.collectionId = Objects.requireNonNull(collectionId);
		this.entryId = Objects.requireNonNull(entryId);
	}

	@PostLoad
	@PostPersist
	void markNotNew() {
		this.isNew = false;
	}

	@Override
	public Key getId() {
		return new Key(collectionId, entryId);
	}

	@Override
	public boolean isNew() {
		return isNew;
	}

	public UUID getCollectionId() {
		return collectionId;
	}

	public UUID getEntryId() {
		return entryId;
	}

	public EntryCollection getCollection() {
		return collection;
	}

	public Entry getEntry() {
		return entry;
	}

	public static class Key implements Serializable {

		private UUID collectionId;

		private UUID entryId;

		public Key() {
		}

		public Key(UUID collectionId, UUID entryId) {
			this.collectionId = collectionId;
			this.entryId = entryId;
		}

		@Override
		public boolean equals(Object o) {
			return o instanceof Key k && Objects.equals(collectionId, k.collectionId) && Objects.equals(entryId, k.entryId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(collectionId, entryId);
		}

	}

}
