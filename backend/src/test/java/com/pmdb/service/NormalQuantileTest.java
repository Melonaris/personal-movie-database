package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/**
 * The inverse standard normal CDF behind the score curve (plan.md → Feature 14 "Score"), against reference values
 * (Python's {@code statistics.NormalDist().inv_cdf}, itself accurate to about 1e-16).
 */
class NormalQuantileTest {

	@Test
	void theMiddleIsZero() {
		assertThat(NormalQuantile.inverseCdf(0.5)).isCloseTo(0.0, within(1e-15));
	}

	@Test
	void matchesReferenceValuesInTheCentralRegion() {
		assertThat(NormalQuantile.inverseCdf(0.975)).isCloseTo(1.9599639845400536, within(1e-12));
		assertThat(NormalQuantile.inverseCdf(0.3)).isCloseTo(-0.5244005127080407, within(1e-12));
		assertThat(NormalQuantile.inverseCdf(0.9)).isCloseTo(1.2815515655446008, within(1e-12));
		assertThat(NormalQuantile.inverseCdf(0.99)).isCloseTo(2.3263478740408408, within(1e-12));
	}

	@Test
	void matchesReferenceValuesInTheTails() {
		// 0.02425 is where Acklam's approximation switches from the central to the tail formula
		assertThat(NormalQuantile.inverseCdf(0.02425)).isCloseTo(-1.9729610513118845, within(1e-12));
		assertThat(NormalQuantile.inverseCdf(0.001)).isCloseTo(-3.090232306167813, within(1e-12));
		assertThat(NormalQuantile.inverseCdf(1e-10)).isCloseTo(-6.361340902404056, within(1e-11));
		assertThat(NormalQuantile.inverseCdf(1e-12)).isCloseTo(-7.034483825301132, within(1e-11));
		assertThat(NormalQuantile.inverseCdf(1 - 1e-12)).isCloseTo(7.034483825301132, within(1e-4));
	}

	@Test
	void isSymmetricAndRising() {
		double previous = Double.NEGATIVE_INFINITY;
		for (int i = 1; i < 1000; i++) {
			double p = i / 1000.0;
			double z = NormalQuantile.inverseCdf(p);
			assertThat(z).isGreaterThan(previous);
			assertThat(z).isCloseTo(-NormalQuantile.inverseCdf(1 - p), within(1e-12));
			previous = z;
		}
	}

	@Test
	void refusesEverythingOutsideTheOpenUnitInterval() {
		for (double p : new double[] { 0, 1, -0.1, 1.1, Double.NaN }) {
			assertThatThrownBy(() -> NormalQuantile.inverseCdf(p)).as("p = " + p)
				.isInstanceOf(IllegalArgumentException.class);
		}
	}

}
