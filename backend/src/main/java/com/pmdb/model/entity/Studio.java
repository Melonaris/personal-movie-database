package com.pmdb.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * A production company from TMDB's {@code production_companies} (movies and series), or one typed by hand (step 21, plan.md → Feature 12). A label like a genre: its own {@code hidden} flag (full mode only) hides only
 * the label, never the entries carrying it. {@code tmdbId} ({@code tmdb_company_id}) is unique; names are not (like genres, V9).
 * Never deleted: one no entry uses any more is kept.
 */
@Entity
@Table(name = "studio")
public class Studio implements CompanyLabel {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "tmdb_company_id", unique = true)
	private Integer tmdbId;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false)
	private boolean hidden;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	protected Studio() {
	}

	public Studio(Integer tmdbId, String name, boolean hidden) {
		this.tmdbId = tmdbId;
		this.name = name;
		this.hidden = hidden;
	}

	@PrePersist
	void onCreate() {
		if (createdAt == null) {
			createdAt = Instant.now();
		}
	}

	@Override
	public UUID getId() {
		return id;
	}

	@Override
	public Integer getTmdbId() {
		return tmdbId;
	}

	@Override
	public void setTmdbId(Integer tmdbId) {
		this.tmdbId = tmdbId;
	}

	@Override
	public String getName() {
		return name;
	}

	@Override
	public boolean isHidden() {
		return hidden;
	}

	@Override
	public void setHidden(boolean hidden) {
		this.hidden = hidden;
	}

}
