package com.pmdb.model;

import com.pmdb.model.entity.Genre;
import com.pmdb.model.entity.Label;
import com.pmdb.model.entity.Network;
import com.pmdb.model.entity.Studio;
import com.pmdb.model.entity.Tag;
import java.util.List;

/**
 * An entry's labels the session may see, each list sorted by name ({@code LabelService.visible}): tags, genres and
 * (step 21) studios and networks. Hidden ones are already left out in normal mode.
 */
public record VisibleLabels(List<Tag> tags, List<Genre> genres, List<Studio> studios, List<Network> networks) {

	public static final VisibleLabels NONE = new VisibleLabels(List.of(), List.of(), List.of(), List.of());

	public VisibleLabels {
		tags = List.copyOf(tags);
		genres = List.copyOf(genres);
		studios = List.copyOf(studios);
		networks = List.copyOf(networks);
	}

	/** The list of a label field ({@code tag}, {@code genre}, {@code studio} or {@code network}). */
	public List<? extends Label> of(String fieldKey) {
		return switch (fieldKey) {
			case "tag" -> tags;
			case "genre" -> genres;
			case "studio" -> studios;
			case "network" -> networks;
			default -> throw new IllegalArgumentException("not a label field: " + fieldKey);
		};
	}

}
