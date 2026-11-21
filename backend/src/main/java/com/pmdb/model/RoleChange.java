package com.pmdb.model;

/**
 * An edit of a role (step 13) with PATCH semantics: the character changes only when {@code characterPresent} (null or
 * blank removes it), the voice flag only when {@code voice} is not null.
 */
public record RoleChange(boolean characterPresent, String character, Boolean voice) {
}
