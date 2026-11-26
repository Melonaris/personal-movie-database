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
import org.hibernate.annotations.DynamicUpdate;

/**
 * An actor (plan.md → Feature 5), stored once and shared by all entries with a role of it ({@link CastRole}). Named
 * {@code person} so crew can reuse it later. Never deleted: it stays when its entries go.
 * <ul>
 * <li>{@code tmdbPersonId}: TMDB's person id, unique (null for an actor added by hand). TMDB actors are linked by it,
 * whether hidden or not, so there is never a second row for the same TMDB person.</li>
 * <li>{@code name}: TMDB's name when the actor was first linked (later renames on TMDB are not taken over), or the name
 * typed for an actor added by hand.</li>
 * <li>{@code pictureUrl}: the picture the user chose (an http / https URL), shown in both modes; null = the
 * stand-in.</li>
 * <li>{@code tmdbProfilePath}: TMDB's profile photo (decision D3), kept for the picture input's *Use TMDB photo*; a new actor from TMDB's cast also gets it as {@code pictureUrl} (D3);
 * also stored for a cast member TMDB flags {@code adult}.</li>
 * <li>{@code pictureUnknown}: the picture is deliberately unknown ("Leave empty" on an actor picture task, step 25,
 * plan.md → Feature 16); only while {@code pictureUrl} is null (V12's CHECK; setting a picture clears it). One mark
 * for both modes (residual risk 9).</li>
 * <li>{@code hidden}: only full mode sets it; a hidden actor doesn't exist in normal mode, and neither does one that no
 * visible, live entry has a role of.</li>
 * </ul>
 * {@code @DynamicUpdate}: an update only writes the columns that changed, so a normal-mode picture change never writes
 * {@code hidden}.
 */
@Entity
@Table(name = "person")
@DynamicUpdate
public class Person {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(unique = true)
	private Integer tmdbPersonId;

	@Column(nullable = false)
	private String name;

	private String pictureUrl;

	private String tmdbProfilePath;

	@Column(nullable = false)
	private boolean pictureUnknown;

	@Column(nullable = false)
	private boolean hidden;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	protected Person() {
	}

	public Person(Integer tmdbPersonId, String name, String tmdbProfilePath) {
		this.tmdbPersonId = tmdbPersonId;
		this.name = name;
		this.tmdbProfilePath = tmdbProfilePath;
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

	public Integer getTmdbPersonId() {
		return tmdbPersonId;
	}

	public String getName() {
		return name;
	}

	public String getPictureUrl() {
		return pictureUrl;
	}

	public void setPictureUrl(String pictureUrl) {
		this.pictureUrl = pictureUrl;
	}

	public String getTmdbProfilePath() {
		return tmdbProfilePath;
	}

	public boolean isPictureUnknown() {
		return pictureUnknown;
	}

	public void setPictureUnknown(boolean pictureUnknown) {
		this.pictureUnknown = pictureUnknown;
	}

	public boolean isHidden() {
		return hidden;
	}

	public void setHidden(boolean hidden) {
		this.hidden = hidden;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
