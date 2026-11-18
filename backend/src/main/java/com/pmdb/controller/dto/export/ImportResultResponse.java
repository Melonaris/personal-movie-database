package com.pmdb.controller.dto.export;

/** What an import did: how many entries were created and how many skipped. */
public record ImportResultResponse(int imported, int skipped) {
}
