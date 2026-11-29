package com.pmdb.model;

/**
 * What a short's link stands for before it is on any entry (plan.md → Feature 22 "While creating"): the stored key and
 * YouTube's title, null when none could be read.
 */
public record ShortPreview(String video, String title) {
}
