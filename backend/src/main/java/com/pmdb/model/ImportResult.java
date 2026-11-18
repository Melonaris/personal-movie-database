package com.pmdb.model;

/** What an import did: how many entries it created, and how many it skipped on request. */
public record ImportResult(int imported, int skipped) {
}
