package ua.geodesy.gracegw.sh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Аналітичні тести повністю нормованих приєднаних функцій Лежандра P̄nm(cos θ).
 * Нормування 4π: ∫₋₁¹ P̄nm·P̄km dt = 2·(2 − δm0)·δnk (Heiskanen & Moritz, 1967, розд. 1-14 [номери рівнянь перевірити]).
 */
class NormalizedLegendreTest {

    /** Степінь моделей GRACE/GRACE-FO. */
    private static final int N_GRACE = 96;
    /** Проміжний степінь для повної перевірки ортонормованості. */
    private static final int N_MEDIUM = 360;
    /** Степінь EIGEN-6C4. */
    private static final int N_HIGH = 2190;

    /** Допуск для замкнених формул низьких степенів. */
    private static final double TOL_CLOSED_FORM = 1e-14;
    /** Допуск при N ≤ 360. */
    private static final double TOL_LOW = 1e-12;
    /** Допуск при N = 2190 далеко від полюсів (sin θ ≥ {@link #POLAR_SIN}). */
    private static final double TOL_HIGH = 1e-11;
    /**
     * Межа полярної зони. Біля полюсів два розв'язки трьохчленної рекурсії майже збігаються,
     * і округлення накопичуються як n²·ε; крім того, dP̄n0/dt ~ n², тож округлення t = cos θ
     * саме дає похибку ~ n²·ε. Тому там допуск — {@link #polarTolerance(int)}.
     */
    private static final double POLAR_SIN = 0.1;
    /** Машинне ε (відстань від 1 до наступного double). */
    private static final double EPS = Math.ulp(1.0);
    /** Нижче цього log₁₀ значення менше за найменше піднормальне double (4,9·10⁻³²⁴) і має дорівнювати 0. */
    private static final double LOG10_UNDERFLOW = -324.0;
    /** Вище цього log₁₀ значення є нормальним double (не піднормальним). */
    private static final double LOG10_NORMAL = -300.0;

    /** Відносний допуск біля полюсів для степеня n: max(TOL_HIGH, n²·ε). */
    private static double polarTolerance(int n) {
        return Math.max(TOL_HIGH, (double) n * n * EPS);
    }

    private static final double[] THETAS = {
        0.0, 1e-8, 1e-3, 0.1, Math.PI / 6, Math.PI / 4, 1.0, Math.PI / 2, 2.0, Math.PI - 1e-3, Math.PI
    };

    // ---------- 1. Замкнені формули ----------

    @Test
    void closedFormsOfLowDegrees() {
        NormalizedLegendre leg = new NormalizedLegendre(N_GRACE);
        for (double theta : THETAS) {
            double c = Math.cos(theta);
            double s = Math.sin(theta);
            double[] p = leg.compute(theta);
            assertEquals(1.0, p[NormalizedLegendre.index(0, 0)], TOL_CLOSED_FORM);
            assertEquals(Math.sqrt(3.0) * c, p[NormalizedLegendre.index(1, 0)], TOL_CLOSED_FORM);
            assertEquals(Math.sqrt(3.0) * s, p[NormalizedLegendre.index(1, 1)], TOL_CLOSED_FORM);
            assertEquals(Math.sqrt(5.0) * (3.0 * c * c - 1.0) / 2.0, p[NormalizedLegendre.index(2, 0)], TOL_CLOSED_FORM);
            assertEquals(Math.sqrt(15.0) * s * c, p[NormalizedLegendre.index(2, 1)], TOL_CLOSED_FORM);
            assertEquals(Math.sqrt(15.0) / 2.0 * s * s, p[NormalizedLegendre.index(2, 2)], TOL_CLOSED_FORM);
        }
    }

    @Test
    void lowDegreeModel() {
        NormalizedLegendre leg = new NormalizedLegendre(0);
        assertEquals(1, NormalizedLegendre.size(0));
        assertEquals(1.0, leg.compute(0.7)[0]);
    }

    // ---------- 2. Полюси ----------

    @Test
    void valuesAtPoles() {
        NormalizedLegendre leg = new NormalizedLegendre(N_HIGH);
        double[] north = new double[NormalizedLegendre.size(N_HIGH)];
        double[] south = new double[NormalizedLegendre.size(N_HIGH)];
        leg.compute(1.0, 0.0, north);
        leg.compute(-1.0, 0.0, south);
        for (int n = 0; n <= N_HIGH; n++) {
            double expected = Math.sqrt(2.0 * n + 1.0);
            double sign = (n % 2 == 0) ? 1.0 : -1.0;
            double tol = polarTolerance(n) * expected;
            assertEquals(expected, north[NormalizedLegendre.index(n, 0)], tol, "n = " + n);
            assertEquals(sign * expected, south[NormalizedLegendre.index(n, 0)], tol, "n = " + n);
            for (int m = 1; m <= n; m++) {
                assertEquals(0.0, north[NormalizedLegendre.index(n, m)], 0.0);
                assertEquals(0.0, south[NormalizedLegendre.index(n, m)], 0.0);
            }
        }
    }

    // ---------- 3. Теорема додавання ----------

    /** Σₘ P̄nm(cos θ)² = 2n + 1 (теорема додавання при ψ = 0; Heiskanen & Moritz, 1967, розд. 1-14 [номер рівняння перевірити]). */
    private static double maxAdditionTheoremError(NormalizedLegendre leg, double[] p, double theta) {
        return maxAdditionTheoremRatio(leg, p, theta, 1.0, false);
    }

    /**
     * Найбільше відношення відносної похибки теореми додавання до допуску.
     * Допуск — baseTol, а в полярній зоні (якщо polar = true) — max(baseTol, n²·ε)·2
     * (сума квадратів подвоює відносну похибку значень).
     */
    private static double maxAdditionTheoremRatio(NormalizedLegendre leg, double[] p, double theta,
                                                  double baseTol, boolean polar) {
        leg.compute(Math.cos(theta), Math.sin(theta), p);
        boolean inPolarZone = polar && Math.sin(theta) < POLAR_SIN;
        double maxErr = 0.0;
        for (int n = 0; n <= leg.maxDegree(); n++) {
            double sum = 0.0;
            for (int m = 0; m <= n; m++) {
                double v = p[NormalizedLegendre.index(n, m)];
                sum += v * v;
            }
            double expected = 2.0 * n + 1.0;
            double tol = inPolarZone ? 2.0 * Math.max(baseTol, (double) n * n * EPS) : baseTol;
            maxErr = Math.max(maxErr, Math.abs(sum - expected) / expected / tol);
        }
        return maxErr;
    }

    @Test
    void additionTheoremGrace() {
        NormalizedLegendre leg = new NormalizedLegendre(N_GRACE);
        double[] p = new double[NormalizedLegendre.size(N_GRACE)];
        double worst = 0.0;
        for (int i = 0; i <= 180; i++) {
            worst = Math.max(worst, maxAdditionTheoremError(leg, p, Math.toRadians(i)));
        }
        for (double theta : THETAS) {
            worst = Math.max(worst, maxAdditionTheoremError(leg, p, theta));
        }
        System.out.printf("Теорема додавання, N = %d: макс. відносна похибка %.2e%n", N_GRACE, worst);
        assertTrue(worst < TOL_LOW, "похибка " + worst);
    }

    @Test
    void additionTheoremHighDegree() {
        NormalizedLegendre leg = new NormalizedLegendre(N_HIGH);
        double[] p = new double[NormalizedLegendre.size(N_HIGH)];
        java.util.List<Double> thetas = new java.util.ArrayList<>();
        for (int i = 0; i <= 90; i++) {
            thetas.add(Math.toRadians(2.0 * i));
        }
        for (double theta : THETAS) {
            thetas.add(theta);
        }
        // Точки повороту θ = arcsin(m/N): тут sinᵐθ < 10⁻³⁰⁸, а P̄Nm ~ 1 — проста рекурсія дає нулі.
        for (int m : new int[] {300, 450, 600, 1000, 1500, 2000}) {
            double theta = Math.asin((double) m / N_HIGH);
            thetas.add(theta);
            thetas.add(Math.PI - theta);
        }
        // Відношення похибки до допуску: < 1 означає, що тест пройдено.
        double worst = 0.0;
        double worstNonPolar = 0.0;
        for (double theta : thetas) {
            double r = maxAdditionTheoremRatio(leg, p, theta, TOL_HIGH, true);
            worst = Math.max(worst, r);
            if (Math.sin(theta) >= POLAR_SIN) {
                worstNonPolar = Math.max(worstNonPolar, r * TOL_HIGH);
            }
        }
        System.out.printf("Теорема додавання, N = %d: поза полярною зоною макс. відносна похибка %.2e; "
                + "макс. відношення похибки до допуску %.2f%n", N_HIGH, worstNonPolar, worst);
        assertTrue(worst < 1.0, "відношення похибки до допуску " + worst);
    }

    // ---------- 4. Секторальні функції проти логарифмічної аналітики ----------

    @Test
    void sectoralValuesAgainstLogarithmicFormula() {
        NormalizedLegendre leg = new NormalizedLegendre(N_HIGH);
        double[] p = new double[NormalizedLegendre.size(N_HIGH)];
        for (double theta : new double[] {Math.PI / 3, Math.PI / 6, Math.toRadians(10.0), Math.toRadians(1.0), 1e-3}) {
            double s = Math.sin(theta);
            leg.compute(Math.cos(theta), s, p);
            // ln P̄mm = m·ln sin θ + ½·ln 3 + ½·Σₖ₌₂ᵐ ln((2k+1)/(2k))
            // (добуток множників секторальної рекурсії, Holmes & Featherstone, 2002, рівн. 13 [перевірити]).
            double logFactor = 0.5 * Math.log(3.0);
            for (int m = 1; m <= N_HIGH; m++) {
                if (m >= 2) {
                    logFactor += 0.5 * Math.log((2.0 * m + 1.0) / (2.0 * m));
                }
                double lnP = m * Math.log(s) + logFactor;
                double log10P = lnP / Math.log(10.0);
                double actual = p[NormalizedLegendre.index(m, m)];
                if (log10P > LOG10_NORMAL) {
                    double expected = Math.exp(lnP);
                    assertEquals(expected, actual, TOL_LOW * expected, "θ = " + theta + ", m = " + m);
                } else if (log10P < LOG10_UNDERFLOW) {
                    assertEquals(0.0, actual, 0.0, "θ = " + theta + ", m = " + m);
                }
            }
        }
    }

    // ---------- 5. Ортонормованість (квадратура Гауса–Лежандра) ----------

    /** Обчислює стовпці P̄nm(tᵢ), n = 0…N, для порядку m у всіх вузлах квадратури. */
    private static double[][] columnsAtNodes(NormalizedLegendre leg, GaussLegendreQuadrature q, int m) {
        double[][] col = new double[q.size()][leg.maxDegree() + 1];
        for (int i = 0; i < q.size(); i++) {
            double t = q.node(i);
            leg.computeOrder(m, t, Math.sqrt((1.0 - t) * (1.0 + t)), col[i]);
        }
        return col;
    }

    /** ∫₋₁¹ P̄nm·P̄km dt за квадратурою. */
    private static double innerProduct(GaussLegendreQuadrature q, double[][] col, int n, int k) {
        double sum = 0.0;
        for (int i = 0; i < q.size(); i++) {
            sum += q.weight(i) * col[i][n] * col[i][k];
        }
        return sum;
    }

    private static double expectedInnerProduct(int m, int n, int k) {
        return (n == k) ? (m == 0 ? 2.0 : 4.0) : 0.0;
    }

    private static double fullOrthonormalityError(int maxDegree) {
        NormalizedLegendre leg = new NormalizedLegendre(maxDegree);
        GaussLegendreQuadrature q = new GaussLegendreQuadrature(maxDegree + 1);
        double worst = 0.0;
        for (int m = 0; m <= maxDegree; m++) {
            double[][] col = columnsAtNodes(leg, q, m);
            for (int n = m; n <= maxDegree; n++) {
                for (int k = n; k <= maxDegree; k++) {
                    double err = Math.abs(innerProduct(q, col, n, k) - expectedInnerProduct(m, n, k));
                    worst = Math.max(worst, err);
                }
            }
        }
        return worst;
    }

    @Test
    void orthonormalityGrace() {
        double worst = fullOrthonormalityError(N_GRACE);
        System.out.printf("Ортонормованість, N = %d: макс. відхилення %.2e%n", N_GRACE, worst);
        assertTrue(worst < TOL_LOW, "відхилення " + worst);
    }

    @Test
    void orthonormalityMediumDegree() {
        double worst = fullOrthonormalityError(N_MEDIUM);
        System.out.printf("Ортонормованість, N = %d: макс. відхилення %.2e%n", N_MEDIUM, worst);
        assertTrue(worst < TOL_LOW, "відхилення " + worst);
    }

    /**
     * N = 2190: повна матриця Грама коштувала б ~10¹³ операцій, тому для вибраних порядків m
     * перевіряємо всі діагональні елементи і повні рядки ⟨P̄nm, P̄km⟩ для вибраних k.
     */
    @Test
    void orthonormalityHighDegree() {
        NormalizedLegendre leg = new NormalizedLegendre(N_HIGH);
        GaussLegendreQuadrature q = new GaussLegendreQuadrature(N_HIGH + 1);
        double worst = 0.0;
        for (int m : new int[] {0, 1, 2, 500, 1000, 2000, 2190}) {
            double[][] col = columnsAtNodes(leg, q, m);
            for (int n = m; n <= N_HIGH; n++) {
                worst = Math.max(worst, Math.abs(innerProduct(q, col, n, n) - expectedInnerProduct(m, n, n)));
            }
            int[] rows = {m, m + 1, m + 2, (m + N_HIGH) / 2, N_HIGH - 1, N_HIGH};
            for (int k : rows) {
                if (k < m || k > N_HIGH) {
                    continue;
                }
                for (int n = m; n <= N_HIGH; n++) {
                    worst = Math.max(worst, Math.abs(innerProduct(q, col, n, k) - expectedInnerProduct(m, n, k)));
                }
            }
        }
        System.out.printf("Ортонормованість, N = %d (вибрані m): макс. відхилення %.2e%n", N_HIGH, worst);
        assertTrue(worst < TOL_HIGH, "відхилення " + worst);
    }

    // ---------- 6. compute і computeOrder узгоджені ----------

    @Test
    void computeAndComputeOrderAgree() {
        NormalizedLegendre leg = new NormalizedLegendre(N_HIGH);
        double[] all = new double[NormalizedLegendre.size(N_HIGH)];
        double[] col = new double[N_HIGH + 1];
        for (double theta : new double[] {1e-3, 0.3, Math.asin(450.0 / N_HIGH), Math.PI / 2, 2.5}) {
            double c = Math.cos(theta);
            double s = Math.sin(theta);
            leg.compute(c, s, all);
            for (int m : new int[] {0, 1, 7, 450, 1999, 2190}) {
                leg.computeOrder(m, c, s, col);
                for (int n = 0; n <= N_HIGH; n++) {
                    double expected = (n < m) ? 0.0 : all[NormalizedLegendre.index(n, m)];
                    assertEquals(expected, col[n], 0.0, "θ = " + theta + ", n = " + n + ", m = " + m);
                }
            }
        }
    }

    // ---------- 7. Аргументи та індексація ----------

    @Test
    void indexing() {
        assertEquals(0, NormalizedLegendre.index(0, 0));
        assertEquals(1, NormalizedLegendre.index(1, 0));
        assertEquals(2, NormalizedLegendre.index(1, 1));
        assertEquals(3, NormalizedLegendre.index(2, 0));
        assertEquals(6, NormalizedLegendre.size(2));
        assertEquals(NormalizedLegendre.size(N_HIGH) - 1, NormalizedLegendre.index(N_HIGH, N_HIGH));
    }

    @Test
    void rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> new NormalizedLegendre(-1));
        NormalizedLegendre leg = new NormalizedLegendre(10);
        assertThrows(IllegalArgumentException.class, () -> leg.compute(1.0, 0.0, new double[5]));
        assertThrows(IllegalArgumentException.class, () -> leg.computeOrder(11, 1.0, 0.0, new double[11]));
        assertThrows(IllegalArgumentException.class, () -> leg.computeOrder(-1, 1.0, 0.0, new double[11]));
        assertThrows(IllegalArgumentException.class, () -> leg.computeOrder(3, 1.0, 0.0, new double[5]));
    }
}
