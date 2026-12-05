package com.pmdb.controller.dto;

/** The body of {@code /version.json}; empty when the container names no version. */
public record VersionResponse(String version) {
}
