package com.pmdb.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * A short video on an entry (step 30, plan.md → Feature 22), a row of {@code entry_short}: a YouTube Short or an
 * Instagram Reel, stored as its key ({@code ShortLinks}: the bare YouTube key or {@code instagram:<code>}), with
 * YouTube's title when one was read while adding. Entry data like the roles, reached only through its entry; not a
 * field. The order is {@code position}, then {@code id}. Deleting the entry deletes its shorts ({@code ON DELETE
 * CASCADE}).
 */
@Entity
@Table(name = "entry_short")
public class EntryShort {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "entry_id", nullable = false, updatable = false)
	private Entry entry;

	@Column(nullable = false, updatable = false)
	private String videoKey;

	@Column(updatable = false)
	private String title;

	@Column(nullable = false)
	private int position;

	protected EntryShort() {
	}

	public EntryShort(Entry entry, String videoKey, String title, int position) {
		this.entry = entry;
		this.videoKey = videoKey;
		this.title = title;
		this.position = position;
	}

	public UUID getId() {
		return id;
	}

	public Entry getEntry() {
		return entry;
	}

	public String getVideoKey() {
		return videoKey;
	}

	public String getTitle() {
		return title;
	}

	public int getPosition() {
		return position;
	}

	public void setPosition(int position) {
		this.position = position;
	}

}
