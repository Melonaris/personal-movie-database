package com.pmdb.service;

/**
 * The inverse of the standard normal CDF, {@code Φ⁻¹(p)}, for the score curve ({@link ScoreCurve}; plan.md → Feature
 * 14 "Score"). Java has none built in and no dependency of the app offers one, so this is Peter Acklam's rational
 * approximation (relative error below 1.15e-9) refined by one step of Halley's method with the complementary error
 * function, which brings it to about 1e-15 in the central region and 1e-12 far in the tails. Pure function.
 */
final class NormalQuantile {

	private static final double[] A = { -3.969683028665376e+01, 2.209460984245205e+02, -2.759285104469687e+02,
			1.383577518672690e+02, -3.066479806614716e+01, 2.506628277459239e+00 };

	private static final double[] B = { -5.447609879822406e+01, 1.615858368580409e+02, -1.556989798598866e+02,
			6.680131188771972e+01, -1.328068155288572e+01 };

	private static final double[] C = { -7.784894002430293e-03, -3.223964580411365e-01, -2.400758277161838e+00,
			-2.549732539343734e+00, 4.374664141464968e+00, 2.938163982698783e+00 };

	private static final double[] D = { 7.784695709041462e-03, 3.224671290700398e-01, 2.445134137142996e+00,
			3.754408661907416e+00 };

	/** Where the approximation switches between the central and the tail formula. */
	private static final double P_LOW = 0.02425;

	private static final double SQRT_2PI = Math.sqrt(2 * Math.PI);

	private NormalQuantile() {
	}

	/**
	 * {@code Φ⁻¹(p)}.
	 *
	 * @param p a probability strictly between 0 and 1
	 * @throws IllegalArgumentException for 0, 1, anything outside and NaN
	 */
	static double inverseCdf(double p) {
		if (!(p > 0 && p < 1)) {
			throw new IllegalArgumentException("p must lie strictly between 0 and 1");
		}
		// the upper half by symmetry: 1 − p is exact for p ≥ 0.5, and the lower half refines without cancellation
		return p > 0.5 ? -lowerHalf(1 - p) : lowerHalf(p);
	}

	/** {@code Φ⁻¹(p)} for 0 < p ≤ 0.5. */
	private static double lowerHalf(double p) {
		double x;
		if (p < P_LOW) {
			double q = Math.sqrt(-2 * Math.log(p));
			x = (((((C[0] * q + C[1]) * q + C[2]) * q + C[3]) * q + C[4]) * q + C[5])
					/ ((((D[0] * q + D[1]) * q + D[2]) * q + D[3]) * q + 1);
		}
		else {
			double q = p - 0.5;
			double r = q * q;
			x = (((((A[0] * r + A[1]) * r + A[2]) * r + A[3]) * r + A[4]) * r + A[5]) * q
					/ (((((B[0] * r + B[1]) * r + B[2]) * r + B[3]) * r + B[4]) * r + 1);
		}
		// one Halley step: e = Φ(x) − p, with Φ(x) = erfc(−x / √2) / 2
		double e = 0.5 * erfc(-x / Math.sqrt(2)) - p;
		double u = e * SQRT_2PI * Math.exp(x * x / 2);
		return x - u / (1 + x * u / 2);
	}

	/**
	 * The complementary error function to near machine precision: W. J. Cody's rational Chebyshev approximations
	 * (1969), as used for the Halley refinement above.
	 */
	static double erfc(double x) {
		double ax = Math.abs(x);
		if (ax <= 0.46875) {
			return 1 - erfSmall(x);
		}
		double scaled = ax <= 4 ? erfcMiddle(ax) : erfcLarge(ax);
		// exp(−x²) in two parts, so the rounding of x² costs no precision (Cody)
		double head = Math.floor(ax * 16) / 16;
		double rest = (ax - head) * (ax + head);
		double result = Math.exp(-head * head) * Math.exp(-rest) * scaled;
		return x < 0 ? 2 - result : result;
	}

	private static final double[] ERF_P = { 3.16112374387056560e00, 1.13864154151050156e02, 3.77485237685302021e02,
			3.20937758913846947e03, 1.85777706184603153e-1 };

	private static final double[] ERF_Q = { 2.36012909523441209e01, 2.44024637934444173e02, 1.28261652607737228e03,
			2.84423683343917062e03 };

	/** erf(x) for |x| ≤ 0.46875. */
	private static double erfSmall(double x) {
		double z = x * x;
		double num = ERF_P[4] * z;
		double den = z;
		for (int i = 0; i < 3; i++) {
			num = (num + ERF_P[i]) * z;
			den = (den + ERF_Q[i]) * z;
		}
		return x * (num + ERF_P[3]) / (den + ERF_Q[3]);
	}

	private static final double[] ERFC_P = { 5.64188496988670089e-1, 8.88314979438837594e00, 6.61191906371416295e01,
			2.98635138197400131e02, 8.81952221241769090e02, 1.71204761263407058e03, 2.05107837782607147e03,
			1.23033935479799725e03, 2.15311535474403846e-8 };

	private static final double[] ERFC_Q = { 1.57449261107098347e01, 1.17693950891312499e02, 5.37181101862009858e02,
			1.62138957456669019e03, 3.29079923573345963e03, 4.36261909014324716e03, 3.43936767414372164e03,
			1.23033935480374942e03 };

	/** erfc(x) · exp(x²) for 0.46875 < x ≤ 4. */
	private static double erfcMiddle(double x) {
		double num = ERFC_P[8] * x;
		double den = x;
		for (int i = 0; i < 7; i++) {
			num = (num + ERFC_P[i]) * x;
			den = (den + ERFC_Q[i]) * x;
		}
		return (num + ERFC_P[7]) / (den + ERFC_Q[7]);
	}

	private static final double[] ERFC_LARGE_P = { 3.05326634961232344e-1, 3.60344899949804439e-1,
			1.25781726111229246e-1, 1.60837851487422766e-2, 6.58749161529837803e-4, 1.63153871373020978e-2 };

	private static final double[] ERFC_LARGE_Q = { 2.56852019228982242e00, 1.87295284992346725e00,
			5.27905102951428412e-1, 6.05183413124413191e-2, 2.33520497626869185e-3 };

	private static final double ONE_OVER_SQRT_PI = 1 / Math.sqrt(Math.PI);

	/** erfc(x) · exp(x²) for x > 4. */
	private static double erfcLarge(double x) {
		double z = 1 / (x * x);
		double num = ERFC_LARGE_P[5] * z;
		double den = z;
		for (int i = 0; i < 4; i++) {
			num = (num + ERFC_LARGE_P[i]) * z;
			den = (den + ERFC_LARGE_Q[i]) * z;
		}
		double r = z * (num + ERFC_LARGE_P[4]) / (den + ERFC_LARGE_Q[4]);
		return (ONE_OVER_SQRT_PI - r) / x;
	}

}
