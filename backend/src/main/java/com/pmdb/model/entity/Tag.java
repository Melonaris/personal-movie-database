package com.pmdb.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * Your own label such as "comfort watch". Unique on (name, hidden), so a visible tag can share its name
 * with a hidden one without a conflict that would reveal the hidden tag.
 */
@Entity
@Table(name = "tag")
public class Tag implements Label {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false)
	private boolean hidden;

	protected Tag() {
	}

	public Tag(String name, boolean hidden) {
		this.name = name;
		this.hidden = hidden;
	}

	public UUID getId() {
		return id;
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
