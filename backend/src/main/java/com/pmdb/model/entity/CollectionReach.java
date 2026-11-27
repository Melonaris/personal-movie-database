package com.pmdb.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * One row of the derived reach table (step 28, plan.md → Feature 20, "Data model"; table {@code collection_reach}):
 * {@code descendant} is reachable from {@code ancestor} through child links, (c, c) included for every collection.
 * {@code visiblePath} is true when at least one such path, both ends included, passes only collections that are not
 * hidden.
 * <p>
 * <b>Read-only</b> ({@link Immutable}, no constructor for callers): only {@code CollectionReachRepository.rebuild()}
 * writes the table, and the entity is only used in Criteria subqueries ({@code VisibilitySpecs.collectionVisibleTo},
 * {@code CollectionRepository.reaches}).
 */
@Entity
@Immutable
@Table(name = "collection_reach")
@IdClass(CollectionReach.Key.class)
public class CollectionReach {

	@Id
	@Column(name = "ancestor_id")
	private UUID ancestorId;

	@Id
	@Column(name = "descendant_id")
	private UUID descendantId;

	@Column(name = "visible_path", nullable = false)
	private boolean visiblePath;

	protected CollectionReach() {
	}

	public UUID getAncestorId() {
		return ancestorId;
	}

	public UUID getDescendantId() {
		return descendantId;
	}

	public boolean isVisiblePath() {
		return visiblePath;
	}

	public static class Key implements Serializable {

		private UUID ancestorId;

		private UUID descendantId;

		public Key() {
		}

		public Key(UUID ancestorId, UUID descendantId) {
			this.ancestorId = ancestorId;
			this.descendantId = descendantId;
		}

		@Override
		public boolean equals(Object o) {
			return o instanceof Key k && Objects.equals(ancestorId, k.ancestorId)
					&& Objects.equals(descendantId, k.descendantId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(ancestorId, descendantId);
		}

	}

}
