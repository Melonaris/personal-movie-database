package com.pmdb.controller.dto.export;

/**
 * Either collection shape of the export (step 28, file version 9): {@link ExportCollection} (normal mode) or
 * {@link FullExportCollection} (full mode).
 */
public sealed interface ExportCollectionView permits ExportCollection, FullExportCollection {

}
