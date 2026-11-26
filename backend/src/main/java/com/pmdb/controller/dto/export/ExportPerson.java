package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/**
 * An actor in the normal-mode export (file version 2, step 13): no {@code hidden} property at all. {@code id} is the
 * actor's id, only a reference for the roles inside the file ({@link ExportRole#person}). {@code pictureUnknown}
 * since file version 8 (step 25): the picture was left empty on purpose.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExportPerson(UUID id, Integer tmdbPersonId, String name, String pictureUrl, String tmdbProfilePath,
		boolean pictureUnknown) implements ExportPersonView {
}
