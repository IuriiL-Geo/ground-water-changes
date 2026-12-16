package ua.geodesy.gracegw.sh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * Тести сферично-гармонічного аналізу на сітці Гауса–Лежандра: аналіз(синтез(x)) = x,
 * рівність Парсеваля, ортонормованість.
 */
class ShAnalysisTest {

    private static final long SEED = 20261216L;

    /** Найбільше відхилення двох наборів коефіцієнтів. */
    static double maxDifference(ShCoefficients a, ShCoefficients b) {
        double max = 0.0;
        for (int n = 0; n <= a.maxDegree(); n++) {
            for (int m = 0; m <= n; m++) {
                max = Math.max(max, Math.abs(a.c(n, m) - b.c(n, m)));
                max = Math.max(max, Math.abs(a.s(n, m) - b.s(n, m)));
            }
        }
        return max;
    }

    private static void assertRoundTrip(int nmax, double tol) {
        ShCoefficients x = ShSynthesisTest.randomCoefficients(nmax, SEED);
        GeographicGrid g = GeographicGrid.gaussLegendre(nmax);
        double[][] f = ShSynthesis.grid(x, null, g);
        ShCoefficients y = ShAnalysis.gaussLegendre(f, g, nmax);
        double err = maxDifference(x, y);
        System.out.printf("аналіз(синтез(x)) − x, N = %d: max |Δ| = %.2e%n", nmax, err);
        assertEquals(0.0, err, tol);
    }

    @Test
    void analysisOfSynthesisReturnsCoefficientsN96() {
        assertRoundTrip(96, 1e-13);
    }

    @Test
    void analysisOfSynthesisReturnsCoefficientsN360() {
        assertRoundTrip(360, 1e-12);
    }

    @Test
    void parsevalEquality() {
        // (1/4π)∫ f² dΩ = Σₙ Σₘ (C̄nm² + S̄nm²) для повністю нормованих функцій (нормування 4π).
        int nmax = 96;
        ShCoefficients x = ShSynthesisTest.randomCoefficients(nmax, SEED);
        GeographicGrid g = GeographicGrid.gaussLegendre(nmax);
        double[][] f = ShSynthesis.grid(x, null, g);
        double dLambda = 2.0 * Math.PI / g.nlon();
        double integral = 0.0;
        for (int i = 0; i < g.nlat(); i++) {
            double row = 0.0;
            for (int j = 0; j < g.nlon(); j++) {
                row += f[i][j] * f[i][j];
            }
            integral += g.gaussWeight(i) * dLambda * row;
        }
        double spectral = 0.0;
        for (int n = 0; n <= nmax; n++) {
            spectral += x.degreeVariance(n);
        }
        double rel = Math.abs(integral / (4.0 * Math.PI) - spectral) / spectral;
        System.out.printf("Парсеваль, N = %d: відносне відхилення %.2e%n", nmax, rel);
        assertEquals(0.0, rel, 1e-13);
    }

    @Test
    void unitCoefficientsAreOrthonormal() {
        int nmax = 12;
        GeographicGrid g = GeographicGrid.gaussLegendre(nmax);
        double maxErr = 0.0;
        for (int n = 0; n <= nmax; n++) {
            for (int m = 0; m <= n; m++) {
                for (int cs = 0; cs < (m == 0 ? 1 : 2); cs++) {
                    ShCoefficients x = new ShCoefficients(nmax);
                    if (cs == 0) {
                        x.setC(n, m, 1.0);
                    } else {
                        x.setS(n, m, 1.0);
                    }
                    ShCoefficients y = ShAnalysis.gaussLegendre(ShSynthesis.grid(x, null, g), g, nmax);
                    maxErr = Math.max(maxErr, maxDifference(x, y));
                }
            }
        }
        assertEquals(0.0, maxErr, 1e-14);
    }

    @Test
    void lowerDegreeAnalysisOnFinerGrid() {
        // Поле степеня 20 на сітці для N′ = 40: аналіз до степеня 20 точний.
        ShCoefficients x = ShSynthesisTest.randomCoefficients(20, SEED);
        GeographicGrid g = GeographicGrid.gaussLegendre(40);
        ShCoefficients y = ShAnalysis.gaussLegendre(ShSynthesis.grid(x, null, g), g, 20);
        assertEquals(0.0, maxDifference(x, y), 1e-13);
    }

    @Test
    void rejectsUnsuitableInput() {
        GeographicGrid g = GeographicGrid.gaussLegendre(10);
        double[][] f = new double[g.nlat()][g.nlon()];
        // Степінь аналізу більший за степінь сітки.
        assertThrows(IllegalArgumentException.class, () -> ShAnalysis.gaussLegendre(f, g, 11));
        // Сітка не Гауса–Лежандра.
        GeographicGrid r = GeographicGrid.regular(-90, 90, 0, 360, 10);
        assertThrows(IllegalArgumentException.class,
                () -> ShAnalysis.gaussLegendre(new double[r.nlat()][r.nlon()], r, 5));
        // Розмір масиву не відповідає сітці.
        assertThrows(IllegalArgumentException.class,
                () -> ShAnalysis.gaussLegendre(new double[g.nlat()][g.nlon() - 1], g, 5));
        // NaN у даних.
        f[3][4] = Double.NaN;
        assertThrows(IllegalArgumentException.class, () -> ShAnalysis.gaussLegendre(f, g, 5));
    }
}
