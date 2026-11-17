package com.pmdb.model.entity;

import com.pmdb.model.field.AppliesTo;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.Immutable;

/**
 * A row of {@code field_definition}: the complete list of stored fields. Rows are only ever written by
 * Flyway migrations; the app reads them at startup and checks them against the code.
 */
@Entity
@Table(name = "field_definition")
@Immutable
public class FieldDefinition {

	@Id
	@Column(name = "field_key")
	private String fieldKey;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private AppliesTo appliesTo;

	@Column(nullable = false)
	private boolean needsInput;

	@Column(nullable = false)
	private int addedInVersion;

	@Column(nullable = false)
	private Instant addedAt;

	protected FieldDefinition() {
	}

	/** For tests of the startup check. */
	public FieldDefinition(String fieldKey, AppliesTo appliesTo, boolean needsInput, int addedInVersion) {
		this.fieldKey = fieldKey;
		this.appliesTo = appliesTo;
		this.needsInput = needsInput;
		this.addedInVersion = addedInVersion;
		this.addedAt = Instant.now();
	}

	public String getFieldKey() {
		return fieldKey;
	}

	public AppliesTo getAppliesTo() {
		return appliesTo;
	}

	public boolean isNeedsInput() {
		return needsInput;
	}

	public int getAddedInVersion() {
		return addedInVersion;
	}

	public Instant getAddedAt() {
		return addedAt;
	}

}
