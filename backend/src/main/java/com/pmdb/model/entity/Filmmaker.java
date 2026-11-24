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
 * A director or creator (step 20, plan.md → Feature 11), stored once and shared by all entries that name it: a movie's
 * {@code Entry.directors}, a series' {@code Entry.creators}. One table for both lists, so a person who created one show
 * and directed a film is one row; not the actors' {@code person}, not the {@code composer}. Never deleted: a filmmaker
 * no entry uses any more is kept.
 * <ul>
 * <li>{@code name}: unique ignoring case (a typed name links the existing filmmaker, which keeps its spelling).</li>
 * <li>{@code tmdbPersonId}: TMDB's person id, unique (null for a name typed by hand); TMDB directors and creators are
 * linked by it first.</li>
 * </ul>
 * No {@code hidden} flag: in normal mode a filmmaker exists only if a visible, live entry names it as director or
 * creator ({@code VisibilitySpecs.filmmakerVisibleTo}).
 */
@Entity
@Table(name = "filmmaker")
public class Filmmaker {

	/** The longest name the database takes ({@code filmmaker_name_check}). */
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

	protected Filmmaker() {
	}

	public Filmmaker(String name, Integer tmdbPersonId) {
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

	/** Fills the TMDB person id of a filmmaker that was typed by hand (linking a TMDB filmmaker by name). */
	public void setTmdbPersonId(Integer tmdbPersonId) {
		this.tmdbPersonId = tmdbPersonId;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
