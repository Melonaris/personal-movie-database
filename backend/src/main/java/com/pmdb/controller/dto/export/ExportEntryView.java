package com.pmdb.controller.dto.export;

/** Either entry shape of the export: {@link ExportEntry} (normal mode) or {@link FullExportEntry} (full mode). */
public sealed interface ExportEntryView permits ExportEntry, FullExportEntry {

}
