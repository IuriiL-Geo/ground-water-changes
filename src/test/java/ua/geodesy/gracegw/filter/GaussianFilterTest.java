package ua.geodesy.gracegw.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.sh.GaussLegendreQuadrature;

/** Ваги фільтра Гауса (Jekeli, 1981, рівн. 59–63). */
class GaussianFilterTest {

    private static final double A = 6378136.3;

    /** Параметр ядра b = ln2/(1 − cos(r/a)) — ядро на відстані r удвічі менше, ніж у центрі. */
    private static double b(double r) {
        return Math.log(2) / (1 - Math.cos(r / A));
    }

    /** Звичайні (ненормовані) поліноми Лежандра Pₙ(y), n = 0…N, рекурсією Бонне. */
    private static double[] legendre(int nmax, double y) {
        double[] p = new double[nmax + 1];
        p[0] = 1;
        if (nmax > 0) {
            p[1] = y;
        }
        for (int n = 1; n < nmax; n++) {
            p[n + 1] = ((2 * n + 1) * y * p[n] - n * p[n - 1]) / (n + 1);
        }
        return p;
    }

    /**
     * Власні значення за означенням (Jekeli, 1981, рівн. 62): βₙ = ∫₋₁¹ b·e^(−b(1−y)) / (1 − e^(−2b)) Pₙ(y) dy.
     * Ядро зосереджене біля y = 1, тому інтегруємо на [1 − 60/b, 1] (поза ним ядро < e^(−60)).
     */
    private static double[] integrated(double bb, int nmax) {
        double lo = Math.max(-1, 1 - 60 / bb);
        GaussLegendreQuadrature q = new GaussLegendreQuadrature(400);
        double[] beta = new double[nmax + 1];
        double half = (1 - lo) / 2;
        for (int i = 0; i < q.size(); i++) {
            double y = lo + half * (q.node(i) + 1);
            double kernel = bb * Math.exp(-bb * (1 - y)) / (1 - Math.exp(-2 * bb));
            double[] p = legendre(nmax, y);
            for (int n = 0; n <= nmax; n++) {
                beta[n] += half * q.weight(i) * kernel * p[n];
            }
        }
        return beta;
    }

    @Test
    void firstWeightsFollowJekeli() {
        double r = 500e3;
        double[] w = GaussianFilter.weights(r, A, 40);
        double bb = b(r);
        assertEquals(41, w.length);
        assertEquals(1.0, w[0], 0);
        assertEquals((1 + Math.exp(-2 * bb)) / (1 - Math.exp(-2 * bb)) - 1 / bb, w[1], 1e-15);
        assertEquals(-3 / bb * w[1] + w[0], w[2], 1e-15);
    }

    @Test
    void agreesWithIntegralDefinition() {
        for (double r : new double[] {200e3, 300e3, 500e3, 1000e3}) {
            int nmax = 96;
            double[] w = GaussianFilter.weights(r, A, nmax);
            double[] ref = integrated(b(r), nmax);
            for (int n = 0; n <= nmax; n++) {
                assertEquals(ref[n], w[n], 1e-14 + 1e-11 * Math.abs(ref[n]), "r = " + r + ", n = " + n);
            }
        }
    }

    @Test
    void halfWidthIsRadius() {
        // B(ψ) = Σ (2n+1) βₙ Pₙ(cos ψ) (Jekeli, 1981, рівн. 61–62): B(r/a) / B(0) = 1/2.
        double r = 500e3;
        int nmax = 400;
        double[] w = GaussianFilter.weights(r, A, nmax);
        double[] p0 = legendre(nmax, 1);
        double[] pr = legendre(nmax, Math.cos(r / A));
        double b0 = 0;
        double br = 0;
        for (int n = 0; n <= nmax; n++) {
            b0 += (2 * n + 1) * w[n] * p0[n];
            br += (2 * n + 1) * w[n] * pr[n];
        }
        assertEquals(0.5, br / b0, 1e-9);
    }

    @Test
    void decreasesMonotonicallyAndMatchesAsymptotics() {
        // Для n ≪ b: βₙ ≈ exp(−n(n+1)/(2b)) (Wahr et al., 1998, наближення після рівн. 32 [перевірити]).
        double r = 300e3;
        double[] w = GaussianFilter.weights(r, A, 400);
        for (int n = 1; n < w.length; n++) {
            assertTrue(w[n] <= w[n - 1], "n = " + n);
            assertTrue(w[n] >= 0, "n = " + n);
        }
        double bb = b(r);
        assertEquals(Math.exp(-60 * 61 / (2 * bb)), w[60], 0.02 * w[60]);
        assertTrue(w[400] < 1e-20);
    }

    @Test
    void largeDegreeTableIsConsistent() {
        // Ваги не залежать від N, до якого їх рахували (зворотний хід стартує достатньо далеко).
        double[] small = GaussianFilter.weights(300e3, A, 60);
        double[] large = GaussianFilter.weights(300e3, A, 2000);
        for (int n = 0; n <= 60; n++) {
            assertEquals(small[n], large[n], 1e-15 * small[n]);
        }
    }

    @Test
    void zeroRadiusMeansNoSmoothing() {
        double[] w = GaussianFilter.weights(0, A, 10);
        for (double x : w) {
            assertEquals(1.0, x, 0);
        }
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> GaussianFilter.weights(-1, A, 10));
        assertThrows(IllegalArgumentException.class, () -> GaussianFilter.weights(300e3, 0, 10));
        assertThrows(IllegalArgumentException.class, () -> GaussianFilter.weights(300e3, A, -1));
    }
}
