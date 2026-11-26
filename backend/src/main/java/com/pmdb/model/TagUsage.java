package com.pmdb.model;

import com.pmdb.model.entity.Tag;

/**
 * A tag with the number of distinct live entries the session can see that carry it (never zero: an unused tag is
 * not listed).
 */
public record TagUsage(Tag tag, long entryCount) {
}
