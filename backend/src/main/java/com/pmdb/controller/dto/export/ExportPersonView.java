package com.pmdb.controller.dto.export;

/** Either actor shape of the export: {@link ExportPerson} (normal mode) or {@link FullExportPerson} (full mode). */
public sealed interface ExportPersonView permits ExportPerson, FullExportPerson {

}
