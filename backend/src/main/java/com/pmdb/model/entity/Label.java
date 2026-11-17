package com.pmdb.model.entity;

import java.util.UUID;

/** What tags and genres have in common: a name and their own {@code hidden} flag, which hides only the label. */
public interface Label {

	UUID getId();

	String getName();

	boolean isHidden();

}
