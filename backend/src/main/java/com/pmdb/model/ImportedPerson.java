package com.pmdb.model;

/**
 * An actor of an import file (version 2, step 13). {@code id} is only a reference inside the file (the roles name it).
 * {@code hidden} is only ever true for a full session (the mapper sees to that).
 */
public record ImportedPerson(String id, Integer tmdbPersonId, String name, String pictureUrl, String tmdbProfilePath,
		boolean hidden) {
}
