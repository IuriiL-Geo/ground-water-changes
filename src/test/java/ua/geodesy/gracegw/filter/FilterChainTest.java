package ua.geodesy.gracegw.filter;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.sh.ShCoefficients;

/** Ланцюжок фільтрів: декореляція → DDK → ваги Гауса в синтезі. */
class FilterChainTest {

    private static final double A = 6378136.3;

    private static ShCoefficients sample() {
        ShCoefficients x = new ShCoefficients(40);
        for (int n = 2; n <= 40; n++) {
            for (int m = 0; m <= n; m++) {
                x.setC(n, m, Math.sin(n * 1.3 + m) * 1e-10);
                if (m > 0) {
                    x.setS(n, m, Math.cos(n * 0.7 - m) * 1e-10);
                }
            }
        }
        return x;
    }

    @Test
    void noneKeepsCoefficientsAndUnitWeights() {
        FilterChain f = FilterChain.none();
        ShCoefficients x = sample();
        ShCoefficients y = f.apply(x);
        assertNotSame(x, y);
        assertEquals(x.c(17, 5), y.c(17, 5), 0);
        double[] w = f.degreeWeights(A, 40);
        for (double v : w) {
            assertEquals(1.0, v, 0);
        }
        assertEquals("NONE", f.name());
    }

    @Test
    void gaussOnlyChangesWeights() {
        FilterChain f = FilterChain.gauss(300e3);
        assertEquals("G300", f.name());
        assertEquals(sample().c(17, 5), f.apply(sample()).c(17, 5), 0);
        assertArrayEquals(GaussianFilter.weights(300e3, A, 40), f.degreeWeights(A, 40), 0);
    }

    @Test
    void destripedGaussAppliesDestripingFirst() {
        FilterChain f = FilterChain.destripedGauss(DestripingFilter.swensonWahr2006(), 200e3);
        assertEquals("DS+G200", f.name());
        ShCoefficients expected = DestripingFilter.swensonWahr2006().apply(sample());
        ShCoefficients y = f.apply(sample());
        assertEquals(expected.s(30, 9), y.s(30, 9), 0);
        assertArrayEquals(GaussianFilter.weights(200e3, A, 40), f.degreeWeights(A, 40), 0);
        assertEquals("DS", FilterChain.destripedGauss(DestripingFilter.swensonWahr2006(), 0).name());
    }

    @Test
    void rejectsNegativeRadius() {
        assertThrows(IllegalArgumentException.class, () -> FilterChain.gauss(-1));
    }
}
