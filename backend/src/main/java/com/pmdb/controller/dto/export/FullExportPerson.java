package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/** An actor in the full-mode export: {@link ExportPerson} plus its {@code hidden} flag. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FullExportPerson(UUID id, Integer tmdbPersonId, String name, String pictureUrl, String tmdbProfilePath,
		boolean pictureUnknown, boolean hidden) implements ExportPersonView {
}
