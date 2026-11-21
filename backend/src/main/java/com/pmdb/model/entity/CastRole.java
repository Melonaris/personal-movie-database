package com.pmdb.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * A role (plan.md → Feature 5): one actor ({@link Person}) playing one character on one entry, a row of
 * {@code entry_cast}. The same actor can have several roles on one entry. Entry data like the seasons, not a field.
 * <ul>
 * <li>{@code characterName}: null = no character; {@code voice}: a voice role.</li>
 * <li>{@code billingOrder} (TMDB's {@code order}, 0 = first-billed) and {@code episodeCount} (series, TMDB's
 * {@code aggregate_credits}) come from TMDB; null for a role added by hand.</li>
 * </ul>
 * Which TMDB role a role is follows from its actor and its character (review R60): the comparison screen counts a TMDB
 * role as attached when the entry has a role of the same actor with the same character, ignoring case and extra
 * spaces ({@code CharacterNames}); there is no TMDB role key.
 * Deleting the entry deletes its roles ({@code ON DELETE CASCADE}); the actor stays.
 */
@Entity
@Table(name = "entry_cast")
public class CastRole {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "entry_id", nullable = false, updatable = false)
	private Entry entry;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "person_id", nullable = false, updatable = false)
	private Person person;

	private String characterName;

	@Column(nullable = false)
	private boolean voice;

	private Integer billingOrder;

	private Integer episodeCount;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	protected CastRole() {
	}

	public CastRole(Entry entry, Person person, String characterName, boolean voice, Integer billingOrder,
			Integer episodeCount) {
		this.entry = entry;
		this.person = person;
		this.characterName = characterName;
		this.voice = voice;
		this.billingOrder = billingOrder;
		this.episodeCount = episodeCount;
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

	public Entry getEntry() {
		return entry;
	}

	public Person getPerson() {
		return person;
	}

	public String getCharacterName() {
		return characterName;
	}

	public void setCharacterName(String characterName) {
		this.characterName = characterName;
	}

	public boolean isVoice() {
		return voice;
	}

	public void setVoice(boolean voice) {
		this.voice = voice;
	}

	public Integer getBillingOrder() {
		return billingOrder;
	}

	public Integer getEpisodeCount() {
		return episodeCount;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

}
