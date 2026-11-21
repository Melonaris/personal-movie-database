package com.pmdb.controller.dto.cast;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Size;

/**
 * {@code PATCH /api/entries/{id}/cast/{roleId}} body (step 13), with PATCH semantics: only the properties present in
 * the JSON change. Jackson only calls the setter of a property that is in the body, so {@code character} records
 * whether it was sent: {@code "character": null} (or blank) removes the character, a body without it leaves it.
 * {@code voice} null = unchanged.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class CastRoleUpdateRequest {

	@Size(max = 200, message = "must be at most 200 characters")
	private String character;

	private boolean characterPresent;

	private Boolean voice;

	public String getCharacter() {
		return character;
	}

	public void setCharacter(String character) {
		this.character = character;
		this.characterPresent = true;
	}

	@JsonIgnore
	public boolean isCharacterPresent() {
		return characterPresent;
	}

	public Boolean getVoice() {
		return voice;
	}

	public void setVoice(Boolean voice) {
		this.voice = voice;
	}

}
