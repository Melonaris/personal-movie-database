package com.pmdb.controller.dto.collection;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * {@code PATCH /api/collections/{id}} body (step 28): {@code {name?, description?, parentIds?}}. <b>Only the
 * properties present in the JSON change</b> (the {@code EntryRequest} pattern: Jackson only calls the setter of a
 * property in the body, and each setter records it): {@code {"description": null}} clears the description, a body
 * without it leaves it. {@code parentIds} is the set of parents after the edit (an empty list takes the collection out
 * of all of them); null or absent leaves the parents.
 * <p>
 * No {@code hidden}: a collection's flag is chosen at creation and never changes (plan.md → Feature 20, decision 4);
 * one sent is ignored like any unknown property, in both modes.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class CollectionUpdateRequest {

	private final Set<String> present = new HashSet<>();

	private String name;

	private String description;

	private List<UUID> parentIds;

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
		present.add("name");
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
		present.add("description");
	}

	public List<UUID> getParentIds() {
		return parentIds;
	}

	public void setParentIds(List<UUID> parentIds) {
		this.parentIds = parentIds;
	}

	/** Whether the property {@code name} was in the body. */
	@JsonIgnore
	public boolean has(String property) {
		return present.contains(property);
	}

}
