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

	/**
	 * The cases the frontend repeats for D4's duplicate dialog: {@code frontend/src/app/utils/character-names.spec.ts}
	 * has the same list. Change both together.
	 */
	static final Object[][] SHARED_CASES = { { "Lady Macbeth", " lady  macbeth ", true },
			{ "Lady Macbeth", "LADY\tMACBETH", true }, { "Lady Macbeth", "Lady\nMacbeth", true },
			{ " x", "X", true }, { "Lady Macbeth", "Lady Macduff", false }, { "Dr. Strangelove", "Dr Strangelove", false },
			{ "Hanna", "Hanna (voice)", false }, { null, "", true }, { null, "   ", true }, { "", "\t", true },
			{ null, "x", false }, { " ", "x", false }, { " x", "x", true }, { "x ", "x", false } };

	@Test
	void theCasesTheFrontendRepeats() {
		for (Object[] c : SHARED_CASES) {
			assertThat(CharacterNames.same((String) c[0], (String) c[1])).as(c[0] + " / " + c[1]).isEqualTo(c[2]);
			assertThat(CharacterNames.same((String) c[1], (String) c[0])).as(c[1] + " / " + c[0]).isEqualTo(c[2]);
		}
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
