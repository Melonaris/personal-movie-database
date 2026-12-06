package com.pmdb.controller.dto.changelog;

import java.util.List;

/** A section of a version ({@code Added}, {@code Changed}, {@code Fixed}, ...) with its entries. */
public record ChangelogSectionResponse(String title, List<String> items) {
}
