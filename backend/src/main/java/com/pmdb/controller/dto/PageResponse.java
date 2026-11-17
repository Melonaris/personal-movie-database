package com.pmdb.controller.dto;

import java.util.List;

/** One page of a list, with the total count (hidden entries are never counted in normal mode). */
public record PageResponse<T>(List<T> items, long total, int page, int size) {
}
