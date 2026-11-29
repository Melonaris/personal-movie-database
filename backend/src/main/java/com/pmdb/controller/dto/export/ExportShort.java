package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A short of an entry (step 30, file version 10): the stored key and YouTube's title, if any. Both modes. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExportShort(String video, String title) {
}
