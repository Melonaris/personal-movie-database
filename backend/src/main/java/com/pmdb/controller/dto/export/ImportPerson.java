package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * An actor of an import file (version 2, step 13), the shape {@link ExportPerson} / {@link FullExportPerson} write.
 * {@code id} is any text the file's roles refer to. The rules are checked by the import service, keyed by position
 * ({@code people[2].pictureUrl}). {@code hidden} is kept as the raw JSON value and only interpreted for a full session.
 * {@code pictureUnknown} (file version 8, step 25): absent (older files) is false.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportPerson(String id, Integer tmdbPersonId, String name, String pictureUrl, String tmdbProfilePath,
		Boolean pictureUnknown, Object hidden) {
}
