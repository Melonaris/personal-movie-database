package com.pmdb.model;

import com.pmdb.model.TmdbValues.CastMember;
import com.pmdb.model.TmdbValues.Role;

/**
 * A {@link CastPick} resolved against TMDB's credits of the entry's title (step 13): TMDB's actor and role, plus the
 * user's character (already trimmed; null = none) and voice flag. Checked before anything is written; attached after
 * the entry is saved.
 */
public record ResolvedRole(CastMember member, Role role, String character, boolean voice) {
}
