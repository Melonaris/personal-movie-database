package com.pmdb.model;

/**
 * An actor of an import file (version 2, step 13). {@code id} is only a reference inside the file (the roles name it).
 * {@code hidden} is only ever true for a full session (the mapper sees to that). {@code pictureUnknown} (file version 8,
 * step 25) only counts for an actor without a picture.
 */
public record ImportedPerson(String id, Integer tmdbPersonId, String name, String pictureUrl, String tmdbProfilePath,
		boolean pictureUnknown, boolean hidden) {
}
