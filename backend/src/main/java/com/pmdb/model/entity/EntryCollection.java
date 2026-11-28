package com.pmdb.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;

/**
 * A collection (step 28, plan.md → Feature 20, {@code V14__collections.sql}; table {@code collection}): the user's own
 * grouping of entries and other collections. Called {@code EntryCollection} because {@code Collection} would clash with
 * {@code java.util.Collection}; everything else says plain "collection". Its members are the link rows
 * {@link CollectionMember} (entries) and {@link CollectionChild} (sub-collections); {@link CollectionReach} is derived
 * from the links.
 * <p>
 * Load collections only through the {@code CollectionRepository} methods that take a {@code SessionContext}: they add
 * the existence rule ({@code VisibilitySpecs.collectionVisibleTo}), so a collection without a member the session sees
 * doesn't exist for it. {@code @DynamicUpdate}: an update only writes the columns that changed.
 * <p>
 * {@code hidden} is chosen at creation and never changes (plan.md → Feature 20, decision 4): no setter, and the column
 * is not updatable. There is no top-level column: a collection is at the top level exactly when it has no parent.
 * <p>
 * {@code updatedAt} changes only with the collection's own fields (name, description), never with members or links
 * (plan.md → Feature 20, "Data model"), so there is no {@code @PreUpdate}: the two setters touch it when the value
 * changes.
 */
@Entity
@Table(name = "collection")
@DynamicUpdate
public class EntryCollection {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false)
	private String name;

	private String description;

	@Column(nullable = false, updatable = false)
	private boolean hidden;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@Column(nullable = false)
	private Instant updatedAt;

	protected EntryCollection() {
	}

	/** {@code name} is already trimmed and checked by the service (1 to 100 characters). */
	public EntryCollection(String name, String description, boolean hidden) {
		this.name = Objects.requireNonNull(name);
		this.description = description;
		this.hidden = hidden;
	}

	@PrePersist
	void onCreate() {
		Instant now = Instant.now();
		if (createdAt == null) {
			createdAt = now;
		}
		if (updatedAt == null) {
			updatedAt = now;
		}
	}

	public UUID getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		if (!Objects.equals(this.name, name)) {
			this.name = Objects.requireNonNull(name);
			touch();
		}
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		if (!Objects.equals(this.description, description)) {
			this.description = description;
			touch();
		}
	}

	public boolean isHidden() {
		return hidden;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	private void touch() {
		if (createdAt != null) {
			updatedAt = Instant.now();
		}
	}

}
