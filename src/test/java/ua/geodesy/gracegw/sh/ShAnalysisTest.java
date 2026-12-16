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

    // ---------- Аналіз середніх по клітинках ----------

    /** Кількість вузлів незалежної квадратури Гауса–Лежандра в клітинці за кожною віссю. */
    private static final int CELL_NODES = 8;

    /**
     * Незалежний еталон для поля, сталого в кожній клітинці: C̄nm = (1/4π) Σ f̄ᵢⱼ ∫_клітинка Ȳnm dΩ,
     * де інтеграл по клітинці береться двовимірною квадратурою Гауса–Лежандра (за θ і за λ),
     * а cos mλ — чисельно, а не аналітично, як у {@link ShAnalysis#blockMeans}.
     */
    private static ShCoefficients referenceBlockAnalysis(double[][] f, GeographicGrid g, int nmax) {
        GaussLegendreQuadrature q = new GaussLegendreQuadrature(CELL_NODES);
        NormalizedLegendre leg = new NormalizedLegendre(nmax);
        int stride = nmax + 1;
        // Таблиця ∫_клітинка_j cos mλ dλ і sin mλ dλ квадратурою.
        double[] lonCos = new double[g.nlon() * stride];
        double[] lonSin = new double[g.nlon() * stride];
        for (int j = 0; j < g.nlon(); j++) {
            double w = Math.toRadians(g.lonWestBound(j));
            double e = Math.toRadians(g.lonEastBound(j));
            double half = 0.5 * (e - w);
            double mid = 0.5 * (e + w);
            for (int r = 0; r < CELL_NODES; r++) {
                double lambda = mid + half * q.node(r);
                for (int m = 0; m <= nmax; m++) {
                    lonCos[j * stride + m] += half * q.weight(r) * Math.cos(m * lambda);
                    lonSin[j * stride + m] += half * q.weight(r) * Math.sin(m * lambda);
                }
            }
        }
        ShCoefficients out = new ShCoefficients(nmax);
        double[] p = new double[NormalizedLegendre.size(nmax)];
        double[] a = new double[stride];
        double[] b = new double[stride];
        for (int i = 0; i < g.nlat(); i++) {
            java.util.Arrays.fill(a, 0.0);
            java.util.Arrays.fill(b, 0.0);
            for (int j = 0; j < g.nlon(); j++) {
                for (int m = 0; m <= nmax; m++) {
                    a[m] += f[i][j] * lonCos[j * stride + m];
                    b[m] += f[i][j] * lonSin[j * stride + m];
                }
            }
            double theta1 = Math.toRadians(90.0 - g.latNorthBound(i));
            double theta2 = Math.toRadians(90.0 - g.latSouthBound(i));
            double half = 0.5 * (theta2 - theta1);
            double mid = 0.5 * (theta2 + theta1);
            for (int r = 0; r < CELL_NODES; r++) {
                double theta = mid + half * q.node(r);
                leg.compute(Math.cos(theta), Math.sin(theta), p);
                double factor = half * q.weight(r) * Math.sin(theta) / (4.0 * Math.PI);
                ShAnalysis.accumulate(p, a, b, factor, nmax, out.cArray(), out.sArray());
            }
        }
        return out;
    }

    private static double[][] randomCells(GeographicGrid g, long seed) {
        java.util.Random rnd = new java.util.Random(seed);
        double[][] f = new double[g.nlat()][g.nlon()];
        for (double[] row : f) {
            for (int j = 0; j < row.length; j++) {
                row[j] = 2.0 * rnd.nextDouble() - 1.0;
            }
        }
        return f;
    }

    @Test
    void blockMeansExactForPiecewiseConstantGlobalField() {
        int nmax = 30;
        GeographicGrid g = GeographicGrid.regular(-90, 90, -180, 180, 1.0);
        double[][] f = randomCells(g, SEED);
        ShCoefficients y = ShAnalysis.blockMeans(f, g, nmax);
        ShCoefficients ref = referenceBlockAnalysis(f, g, nmax);
        double err = maxDifference(ref, y);
        System.out.printf("blockMeans, глобальна сітка 1°, N = %d: max |Δ| = %.2e%n", nmax, err);
        assertEquals(0.0, err, 1e-14);
    }

    @Test
    void blockMeansExactForRegionalGrid() {
        int nmax = 60;
        GeographicGrid g = GeographicGrid.regular(44, 53, 22, 41, 0.25);
        double[][] f = randomCells(g, SEED + 1);
        double err = maxDifference(referenceBlockAnalysis(f, g, nmax), ShAnalysis.blockMeans(f, g, nmax));
        System.out.printf("blockMeans, Україна 0,25°, N = %d: max |Δ| = %.2e%n", nmax, err);
        assertEquals(0.0, err, 1e-14);
    }

    @Test
    void blockMeansOfPolarCapMatchClosedForms() {
        // Шапка φ ≥ 60° з одиниць, поза нею 0. t₀ = sin 60°.
        // C̄00 = (1 − t₀)/2; C̄10 = (√3/4)(1 − t₀²); C̄20 = (√5/4)(t₀ − t₀³); m > 0 — нулі.
        GeographicGrid g = GeographicGrid.regular(60, 90, -180, 180, 0.5);
        double[][] f = new double[g.nlat()][g.nlon()];
        for (double[] row : f) {
            java.util.Arrays.fill(row, 1.0);
        }
        ShCoefficients y = ShAnalysis.blockMeans(f, g, 10);
        double t0 = Math.sin(Math.toRadians(60.0));
        assertEquals((1.0 - t0) / 2.0, y.c(0, 0), 1e-15);
        assertEquals(Math.sqrt(3.0) / 4.0 * (1.0 - t0 * t0), y.c(1, 0), 1e-15);
        assertEquals(Math.sqrt(5.0) / 4.0 * (t0 - t0 * t0 * t0), y.c(2, 0), 1e-15);
        for (int n = 1; n <= 10; n++) {
            for (int m = 1; m <= n; m++) {
                assertEquals(0.0, y.c(n, m), 1e-15);
                assertEquals(0.0, y.s(n, m), 1e-15);
            }
        }
    }

    @Test
    void blockMeansRejectsUnsuitableInput() {
        GeographicGrid g = GeographicGrid.regular(44, 53, 22, 41, 1.0);
        double[][] f = new double[g.nlat()][g.nlon()];
        f[2][3] = Double.NaN;
        assertThrows(IllegalArgumentException.class, () -> ShAnalysis.blockMeans(f, g, 5));
        GeographicGrid gl = GeographicGrid.gaussLegendre(5);
        assertThrows(IllegalArgumentException.class,
                () -> ShAnalysis.blockMeans(new double[gl.nlat()][gl.nlon()], gl, 5));
        assertThrows(IllegalArgumentException.class,
                () -> ShAnalysis.blockMeans(new double[g.nlat()][g.nlon()], g, -1));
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
