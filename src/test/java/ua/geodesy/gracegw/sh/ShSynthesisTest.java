package ua.geodesy.gracegw.sh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Тести сферично-гармонічного синтезу f(θ,λ) = Σₙ wₙ Σₘ P̄nm(cos θ)[C̄nm cos mλ + S̄nm sin mλ].
 */
class ShSynthesisTest {

    private static final double TOL = 1e-14;
    private static final long SEED = 20261216L;

    /** Сітка з точками біля полюсів і на різних довготах. */
    private static final GeographicGrid GRID = GeographicGrid.regular(-90, 90, -180, 180, 7.5);

    /** Випадкові коефіцієнти в [−1, 1], S̄n0 = 0. */
    static ShCoefficients randomCoefficients(int maxDegree, long seed) {
        Random rnd = new Random(seed);
        ShCoefficients x = new ShCoefficients(maxDegree);
        for (int n = 0; n <= maxDegree; n++) {
            for (int m = 0; m <= n; m++) {
                x.setC(n, m, 2.0 * rnd.nextDouble() - 1.0);
                if (m > 0) {
                    x.setS(n, m, 2.0 * rnd.nextDouble() - 1.0);
                }
            }
        }
        return x;
    }

    /** Порівнює синтез одного коефіцієнта з функцією f(θ, λ) у кожному вузлі сітки. */
    private interface Expected {
        double value(double theta, double lambda);
    }

    private static void assertSingle(ShCoefficients x, Expected f) {
        double[][] v = ShSynthesis.grid(x, null, GRID);
        for (int i = 0; i < GRID.nlat(); i++) {
            double theta = Math.PI / 2 - Math.toRadians(GRID.latitude(i));
            for (int j = 0; j < GRID.nlon(); j++) {
                double lambda = Math.toRadians(GRID.longitude(j));
                assertEquals(f.value(theta, lambda), v[i][j], TOL, "i = " + i + ", j = " + j);
            }
        }
    }

    @Test
    void singleCoefficientsGiveClosedForms() {
        ShCoefficients x = new ShCoefficients(2);
        x.setC(0, 0, 1.0);
        assertSingle(x, (t, l) -> 1.0);

        x = new ShCoefficients(2);
        x.setC(1, 0, 1.0);
        assertSingle(x, (t, l) -> Math.sqrt(3.0) * Math.cos(t));

        x = new ShCoefficients(2);
        x.setC(1, 1, 1.0);
        assertSingle(x, (t, l) -> Math.sqrt(3.0) * Math.sin(t) * Math.cos(l));

        x = new ShCoefficients(2);
        x.setS(1, 1, 1.0);
        assertSingle(x, (t, l) -> Math.sqrt(3.0) * Math.sin(t) * Math.sin(l));

        // P̄22 = (√15/2)·sin²θ (Heiskanen & Moritz, 1967, розд. 1-14 [перевірити]).
        x = new ShCoefficients(2);
        x.setC(2, 2, 1.0);
        assertSingle(x, (t, l) -> Math.sqrt(15.0) / 2.0 * Math.pow(Math.sin(t), 2) * Math.cos(2 * l));
    }

    @Test
    void degreeWeightsScaleEachDegree() {
        ShCoefficients x = randomCoefficients(10, SEED);
        double[] w = new double[11];
        for (int n = 0; n <= 10; n++) {
            w[n] = 1.0 + 0.5 * n;
        }
        ShCoefficients scaled = x.copy();
        for (int n = 0; n <= 10; n++) {
            for (int m = 0; m <= n; m++) {
                scaled.setC(n, m, x.c(n, m) * w[n]);
                scaled.setS(n, m, x.s(n, m) * w[n]);
            }
        }
        double[][] a = ShSynthesis.grid(x, w, GRID);
        double[][] b = ShSynthesis.grid(scaled, null, GRID);
        for (int i = 0; i < GRID.nlat(); i++) {
            for (int j = 0; j < GRID.nlon(); j++) {
                assertEquals(b[i][j], a[i][j], 1e-12);
            }
        }
    }

    @Test
    void randomFieldMatchesNaiveDoubleSum() {
        int nmax = 96;
        ShCoefficients x = randomCoefficients(nmax, SEED);
        GeographicGrid g = GeographicGrid.regular(44, 53, 22, 41, 0.5);
        double[][] v = ShSynthesis.grid(x, null, g);
        NormalizedLegendre leg = new NormalizedLegendre(nmax);
        double maxErr = 0.0;
        for (int i = 0; i < g.nlat(); i += 3) {
            double[] p = leg.compute(Math.PI / 2 - Math.toRadians(g.latitude(i)));
            for (int j = 0; j < g.nlon(); j += 5) {
                double lambda = Math.toRadians(g.longitude(j));
                double sum = 0.0;
                for (int n = 0; n <= nmax; n++) {
                    for (int m = 0; m <= n; m++) {
                        int k = NormalizedLegendre.index(n, m);
                        sum += p[k] * (x.c(n, m) * Math.cos(m * lambda) + x.s(n, m) * Math.sin(m * lambda));
                    }
                }
                maxErr = Math.max(maxErr, Math.abs(sum - v[i][j]) / Math.max(1.0, Math.abs(sum)));
            }
        }
        assertEquals(0.0, maxErr, 1e-12);
    }

    @Test
    void pointsAgreeWithGrid() {
        ShCoefficients x = randomCoefficients(60, SEED);
        double[][] v = ShSynthesis.grid(x, null, GRID);
        int[][] ij = {{0, 0}, {5, 17}, {12, 40}, {23, 47}};
        double[] lat = new double[ij.length];
        double[] lon = new double[ij.length];
        for (int k = 0; k < ij.length; k++) {
            lat[k] = GRID.latitude(ij[k][0]);
            lon[k] = GRID.longitude(ij[k][1]);
        }
        double[] p = ShSynthesis.points(x, null, lat, lon);
        for (int k = 0; k < ij.length; k++) {
            double expected = v[ij[k][0]][ij[k][1]];
            assertEquals(expected, p[k], 1e-12);
            assertEquals(expected, ShSynthesis.point(x, null, lat[k], lon[k]), 1e-12);
        }
    }

    @Test
    void rejectsWrongWeightLength() {
        ShCoefficients x = new ShCoefficients(3);
        assertThrows(IllegalArgumentException.class, () -> ShSynthesis.grid(x, new double[3], GRID));
        assertThrows(IllegalArgumentException.class, () -> ShSynthesis.point(x, new double[5], 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> ShSynthesis.points(x, null, new double[2], new double[3]));
    }
}
