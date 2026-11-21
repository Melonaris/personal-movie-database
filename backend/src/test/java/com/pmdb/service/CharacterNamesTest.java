package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Review R60: when two character texts name the same character (the attached check and the duplicate skip). */
class CharacterNamesTest {

	@Test
	void caseAndExtraSpacesDoNotCount() {
		assertThat(CharacterNames.same("Group Capt. Lionel Mandrake", "  group capt.   LIONEL\tmandrake ")).isTrue();
		assertThat(CharacterNames.same("Dr. Strangelove", "Dr Strangelove")).as("other characters count").isFalse();
		assertThat(CharacterNames.same("Hanna", "Hanna (voice)")).isFalse();
	}

	@Test
	void noCharacterIsOnlyNoCharacter() {
		assertThat(CharacterNames.same(null, " ")).isTrue();
		assertThat(CharacterNames.same(null, "")).isTrue();
		assertThat(CharacterNames.same(null, "x")).isFalse();
		assertThat(CharacterNames.key(null)).isEmpty();
	}

	@Test
	void aPairIsTheActorAndTheCharacter() {
		UUID a = UUID.randomUUID();
		assertThat(CharacterNames.pair(a, "Wirt")).isEqualTo(CharacterNames.pair(a, " WIRT"));
		assertThat(CharacterNames.pair(a, "Wirt")).isNotEqualTo(CharacterNames.pair(UUID.randomUUID(), "Wirt"));
		assertThat(CharacterNames.tmdbPair(109, "Wirt")).isEqualTo(CharacterNames.tmdbPair(109, "wirt "))
			.isNotEqualTo(CharacterNames.tmdbPair(110, "Wirt"));
	}

}
