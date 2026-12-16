package ua.geodesy.gracegw.sh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Тести вузлів і ваг квадратури Гауса–Лежандра на [-1, 1]. */
class GaussLegendreQuadratureTest {

    /** Допуск для вузлів, ваг і інтегралів (кілька одиниць ε машинної арифметики). */
    private static final double TOLERANCE = 1e-14;
    /** Для K ~ 2200 похибки підсумовування більші, але не перевищують ~K·ε. */
    private static final double TOLERANCE_LARGE_K = 1e-12;
    /** Кількість вузлів для N = 2190 (EIGEN-6C4): K = N + 1. */
    private static final int LARGE_K = 2191;

    @Test
    void twoPointRule() {
        GaussLegendreQuadrature q = new GaussLegendreQuadrature(2);
        double node = 1.0 / Math.sqrt(3.0);
        assertEquals(-node, q.node(0), TOLERANCE);
        assertEquals(node, q.node(1), TOLERANCE);
        assertEquals(1.0, q.weight(0), TOLERANCE);
        assertEquals(1.0, q.weight(1), TOLERANCE);
    }

    @Test
    void onePointRule() {
        GaussLegendreQuadrature q = new GaussLegendreQuadrature(1);
        assertEquals(0.0, q.node(0), 0.0);
        assertEquals(2.0, q.weight(0), TOLERANCE);
    }

    @Test
    void weightsSumToTwoAndNodesAreSymmetricAndIncreasing() {
        for (int k = 1; k <= 97; k++) {
            checkStructure(new GaussLegendreQuadrature(k), TOLERANCE);
        }
        checkStructure(new GaussLegendreQuadrature(LARGE_K), TOLERANCE_LARGE_K);
    }

    private static void checkStructure(GaussLegendreQuadrature q, double tol) {
        int k = q.size();
        double sum = 0.0;
        for (int i = 0; i < k; i++) {
            sum += q.weight(i);
            assertTrue(q.weight(i) > 0.0);
            assertTrue(q.node(i) > -1.0 && q.node(i) < 1.0);
            if (i > 0) {
                assertTrue(q.node(i) > q.node(i - 1), "вузли мають зростати, K = " + k);
            }
            assertEquals(-q.node(k - 1 - i), q.node(i), 0.0, "симетрія вузлів, K = " + k);
            assertEquals(q.weight(k - 1 - i), q.weight(i), 0.0, "симетрія ваг, K = " + k);
        }
        assertEquals(2.0, sum, tol, "сума ваг, K = " + k);
    }

    @Test
    void integratesPolynomialsExactly() {
        for (int k = 1; k <= 40; k++) {
            GaussLegendreQuadrature q = new GaussLegendreQuadrature(k);
            for (int p = 0; p <= 2 * k - 1; p++) {
                double sum = 0.0;
                for (int i = 0; i < k; i++) {
                    sum += q.weight(i) * Math.pow(q.node(i), p);
                }
                // ∫₋₁¹ t^p dt = 2/(p+1) для парних p, 0 — для непарних.
                double exact = (p % 2 == 0) ? 2.0 / (p + 1) : 0.0;
                assertEquals(exact, sum, TOLERANCE, "K = " + k + ", p = " + p);
            }
        }
    }

    @Test
    void rejectsNonPositiveSize() {
        assertThrows(IllegalArgumentException.class, () -> new GaussLegendreQuadrature(0));
    }
}
