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
 * One sub-collection link (step 28, plan.md → Feature 20; table {@code collection_child}): {@code child} is a member
 * of {@code parent}. The links form a DAG (any number of parents, no loops: {@code CollectionService} refuses a link
 * whose child already reaches the parent). A deleted collection takes its links with it ({@code ON DELETE CASCADE}).
 * <p>
 * {@code hidden} is both ends' flag: the table's composite foreign keys {@code (parent_id, hidden)} and
 * {@code (child_id, hidden)} → {@code collection (id, hidden)} make the database refuse a link between a hidden and a
 * normal collection (plan.md → Feature 20, decision 4); {@link #between} refuses it before.
 * <p>
 * The id is assigned (parent id + child id), so the entity is {@link Persistable} like {@link RoundEntry}: Spring
 * Data's {@code save} persists it instead of merging it.
 */
@Entity
@Table(name = "collection_child")
@IdClass(CollectionChild.Key.class)
public class CollectionChild implements Persistable<CollectionChild.Key> {

	@Id
	@Column(name = "parent_id")
	private UUID parentId;

	@Id
	@Column(name = "child_id")
	private UUID childId;

	@Column(nullable = false, updatable = false)
	private boolean hidden;

	/** Read-only association for queries that must look at the parent (its hidden flag, the existence rule). */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "parent_id", insertable = false, updatable = false)
	private EntryCollection parent;

	/** Read-only association for queries that must look at the child. */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "child_id", insertable = false, updatable = false)
	private EntryCollection child;

	@Transient
	private boolean isNew = true;

	protected CollectionChild() {
	}

	/** A link with both ends' flag {@code hidden} (the database checks that both ends have it). */
	public CollectionChild(UUID parentId, UUID childId, boolean hidden) {
		if (Objects.equals(parentId, childId)) {
			throw new IllegalArgumentException("a collection can't be its own child");
		}
		this.parentId = Objects.requireNonNull(parentId);
		this.childId = Objects.requireNonNull(childId);
		this.hidden = hidden;
	}

	/** The link {@code parent} → {@code child}; both must have the same hidden flag. */
	public static CollectionChild between(EntryCollection parent, EntryCollection child) {
		if (parent.isHidden() != child.isHidden()) {
			throw new IllegalArgumentException("a hidden and a normal collection can't be linked");
		}
		return new CollectionChild(parent.getId(), child.getId(), parent.isHidden());
	}

	@PostLoad
	@PostPersist
	void markNotNew() {
		this.isNew = false;
	}

	@Override
	public Key getId() {
		return new Key(parentId, childId);
	}

	@Override
	public boolean isNew() {
		return isNew;
	}

	public UUID getParentId() {
		return parentId;
	}

	public UUID getChildId() {
		return childId;
	}

	public boolean isHidden() {
		return hidden;
	}

	public EntryCollection getParent() {
		return parent;
	}

	public EntryCollection getChild() {
		return child;
	}

	public static class Key implements Serializable {

		private UUID parentId;

		private UUID childId;

		public Key() {
		}

		public Key(UUID parentId, UUID childId) {
			this.parentId = parentId;
			this.childId = childId;
		}

		@Override
		public boolean equals(Object o) {
			return o instanceof Key k && Objects.equals(parentId, k.parentId) && Objects.equals(childId, k.childId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(parentId, childId);
		}

	}

}
