package com.pmdb.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * A named search: the JSON the search endpoint takes ({@code {filter, sort}}), stored as the client sent it after the
 * service checked it. It belongs to the mode it was created in ({@link #isFullAccess()}), see
 * {@code VisibilitySpecs.savedSearchVisibleTo}.
 */
@Entity
@Table(name = "saved_search")
public class SavedSearch {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false, length = 100)
	private String name;

	@Column(nullable = false, columnDefinition = "text")
	private String definition;

	@Column(nullable = false, updatable = false)
	private boolean fullAccess;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	protected SavedSearch() {
	}

	public SavedSearch(String name, String definition, boolean fullAccess) {
		this.name = name;
		this.definition = definition;
		this.fullAccess = fullAccess;
		this.createdAt = Instant.now();
	}

	public UUID getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getDefinition() {
		return definition;
	}

	public boolean isFullAccess() {
		return fullAccess;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
