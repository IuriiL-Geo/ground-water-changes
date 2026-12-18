package ua.geodesy.gracegw.corr;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.MasconGain.GainPolicy;
import ua.geodesy.gracegw.io.GridSeries;
import ua.geodesy.gracegw.sh.GeographicGrid;

/** Правила застосування коефіцієнтів підсилення масконів і оцінювач k (Landerer &amp; Swenson, 2012). */
class MasconGainTest {

    private static final GeographicGrid G = GeographicGrid.regular(44, 45, 22, 24, 1.0);

    /** Дві клітинки: суходіл (0) і океан (1); два місяці. */
    private static GridSeries series() {
        LocalDateTime[] t = {LocalDateTime.of(2005, 1, 16, 0, 0), LocalDateTime.of(2005, 2, 15, 0, 0)};
        return GridSeries.ofTimes("lwe_thickness", "mm", "EWH", G, t,
                new double[][][] {{{10, 20}}, {{-4, 8}}});
    }

    private static final double[][] LAND = {{1, 0}};

    @Test
    void none() {
        var r = MasconGain.apply(series(), new double[][] {{1.5, 2.0}}, LAND, GainPolicy.NONE);
        assertArrayEquals(new double[] {10, 20}, r.series().values()[0][0], 0);
        assertEquals(0, r.changedCells());
    }

    @Test
    void asGivenEverywhereWithFiniteFactor() {
        var r = MasconGain.apply(series(), new double[][] {{1.5, 2.0}}, LAND, GainPolicy.AS_GIVEN);
        assertArrayEquals(new double[] {15, 40}, r.series().values()[0][0], 0);
        assertArrayEquals(new double[] {-6, 16}, r.series().values()[1][0], 0);
        assertEquals(2, r.changedCells());
        // Клітинка без коефіцієнта (NaN, океан у JPL) не змінюється.
        var r2 = MasconGain.apply(series(), new double[][] {{1.5, Double.NaN}}, LAND, GainPolicy.AS_GIVEN);
        assertArrayEquals(new double[] {15, 20}, r2.series().values()[0][0], 0);
    }

    @Test
    void landOnly() {
        var r = MasconGain.apply(series(), new double[][] {{1.5, 2.0}}, LAND, GainPolicy.LAND_ONLY);
        assertArrayEquals(new double[] {15, 20}, r.series().values()[0][0], 0);
    }

    @Test
    void landNonNegativeKeepsCellsWithNegativeFactor() {
        var r = MasconGain.apply(series(), new double[][] {{-0.19, 2.0}}, LAND, GainPolicy.LAND_NONNEGATIVE);
        assertArrayEquals(new double[] {10, 20}, r.series().values()[0][0], 0);
        assertEquals(1, r.negativeCells());
        assertEquals(0, r.changedCells());
        var asGiven = MasconGain.apply(series(), new double[][] {{-0.19, 2.0}}, LAND, GainPolicy.LAND_ONLY);
        assertEquals(-1.9, asGiven.series().values()[0][0][0], 1e-12);
        assertEquals(1, asGiven.negativeCells());
    }

    @Test
    void inputIsNotModified() {
        GridSeries s = series();
        MasconGain.apply(s, new double[][] {{1.5, 2.0}}, LAND, GainPolicy.AS_GIVEN);
        assertEquals(10, s.values()[0][0][0], 0);
    }

    @Test
    void shapeMismatchIsError() {
        assertThrows(IllegalArgumentException.class,
                () -> MasconGain.apply(series(), new double[][] {{1.5}}, LAND, GainPolicy.AS_GIVEN));
    }

    /** k мінімізує Σ(y − k·x)²: k = Σxy/Σx². Для y = 1,3·x відновлюється точно. */
    @Test
    void estimatorRecoversKnownFactor() {
        double[] x = {1, -2, 3.5, 0.2, -7};
        double[] y = new double[x.length];
        for (int i = 0; i < x.length; i++) {
            y[i] = 1.3 * x[i];
        }
        assertEquals(1.3, MasconGain.estimate(y, x), 1e-14);
        // Із шумом, ортогональним до x, оцінка не змінюється.
        double[] noisy = y.clone();
        noisy[0] += 2;
        noisy[1] += 1;
        assertEquals(1.3, MasconGain.estimate(noisy, x), 1e-14);
        assertTrue(Double.isNaN(MasconGain.estimate(new double[] {1}, new double[] {0})));
    }
}
