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
 * A composer (plan.md → Feature 6), stored once and shared by all entries that name it ({@code Entry.composer}). Its
 * own table, not the actors' {@code person}. Never deleted: a composer no entry uses any more is kept.
 * <ul>
 * <li>{@code name}: unique ignoring case (a typed name links the existing composer, which keeps its spelling).</li>
 * <li>{@code tmdbPersonId}: TMDB's person id, unique (null for a composer typed by hand); TMDB composers are linked by
 * it first.</li>
 * </ul>
 * No {@code hidden} flag: in normal mode a composer exists only if a visible, live entry names it
 * ({@code VisibilitySpecs.composerVisibleTo}).
 */
@Entity
@Table(name = "composer")
public class Composer {

	/** The longest name the database takes ({@code composer_name_check}). */
	public static final int MAX_NAME = 300;

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false)
	private String name;

	@Column(unique = true)
	private Integer tmdbPersonId;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	protected Composer() {
	}

	public Composer(String name, Integer tmdbPersonId) {
		this.name = name;
		this.tmdbPersonId = tmdbPersonId;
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

	public String getName() {
		return name;
	}

	public Integer getTmdbPersonId() {
		return tmdbPersonId;
	}

	/** Fills the TMDB person id of a composer that was typed by hand (linking a TMDB composer by name). */
	public void setTmdbPersonId(Integer tmdbPersonId) {
		this.tmdbPersonId = tmdbPersonId;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
