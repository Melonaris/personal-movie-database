package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A composer of an import file (step 15, file version 3): {@code id} is the reference an entry's {@code composer} uses
 * inside the file. Linked by {@code tmdbPersonId}, else by name ignoring case, else created.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportComposer(String id, String name, Integer tmdbPersonId) {
}
