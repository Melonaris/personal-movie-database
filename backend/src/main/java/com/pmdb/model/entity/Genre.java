package com.pmdb.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** A genre from TMDB. Its own {@code hidden} flag hides only the label, never the entries carrying it. */
@Entity
@Table(name = "genre")
public class Genre implements Label {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(unique = true)
	private Integer tmdbGenreId;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false)
	private boolean hidden;

	protected Genre() {
	}

	public Genre(Integer tmdbGenreId, String name) {
		this.tmdbGenreId = tmdbGenreId;
		this.name = name;
	}

	public UUID getId() {
		return id;
	}

	public Integer getTmdbGenreId() {
		return tmdbGenreId;
	}

	/** Fills the TMDB genre id of a genre that was created without one (see LabelService: backfill by name). */
	public void setTmdbGenreId(Integer tmdbGenreId) {
		this.tmdbGenreId = tmdbGenreId;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public boolean isHidden() {
		return hidden;
	}

	public void setHidden(boolean hidden) {
		this.hidden = hidden;
	}

}
