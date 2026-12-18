package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.geodesy.gracegw.hydro.PolygonTest.ring;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.filter.FilterChain;
import ua.geodesy.gracegw.sh.GeographicGrid;

/**
 * Маса водосховищ як шар EWH: пряме середнє по регіону і середнє після шляху даних GRACE
 * (аналіз до N, коефіцієнти Стокса, C̄₀₀ = 0, фільтр, синтез).
 */
class SurfaceWaterTest {

    private static final double A = 6378136.3;
    private static final GeographicGrid FINE = GeographicGrid.regular(43, 58, 16, 42, 0.1);
    private static final GeographicGrid TARGET = GeographicGrid.regular(43, 58, 16, 42, 0.5);
    /** «Водосховище» 1° × 1° і регіон 13° × 6° навколо нього. */
    private static final Polygon RESERVOIR = Polygon.of(List.<double[][]>of(ring(33, 47, 34, 47, 34, 48, 33, 48, 33, 47)));
    private static final Polygon BOX = Polygon.of(List.<double[][]>of(ring(25, 46, 38, 46, 38, 52, 25, 52, 25, 46)));

    private static double[] factors(int nmax) {
        double[] f = new double[nmax + 1];
        for (int n = 0; n <= nmax; n++) {
            f[n] = 0.5 * (2 * n + 1);
        }
        return f;
    }

    @Test
    void unitLayerHoldsOneCubicKilometre() {
        RegionMask res = RegionMask.of(FINE, 4, List.of(RESERVOIR));
        double[][] layer = SurfaceWater.unitLayer(res);
        double r2 = HydroConstants.EARTH_MEAN_RADIUS * HydroConstants.EARTH_MEAN_RADIUS;
        double volume = 0;
        for (int i = 0; i < FINE.nlat(); i++) {
            for (int j = 0; j < FINE.nlon(); j++) {
                volume += layer[i][j] * 1e-3 * FINE.cellArea(i, j) * r2;   // мм → м, × площа, м²
            }
        }
        assertEquals(1e9, volume, 1e-6 * 1e9);
        // Пряме середнє по регіону: 1 км³ / площа регіону, мм.
        RegionMask box = RegionMask.of(FINE, 4, List.of(BOX));
        assertEquals(1e9 / box.area() * 1e3, box.mean(layer), 1e-9 * box.mean(layer));
    }

    @Test
    void gracePathWithoutFilterApproachesDirectMean() {
        RegionMask res = RegionMask.of(FINE, 4, List.of(RESERVOIR));
        double[][] layer = SurfaceWater.unitLayer(res);
        RegionMask boxFine = RegionMask.of(FINE, 4, List.of(BOX));
        RegionMask boxTarget = RegionMask.of(TARGET, 4, List.of(BOX));
        double direct = boxFine.mean(layer);
        double full = boxTarget.mean(SurfaceWater.throughGracePath(layer, FINE, TARGET, FilterChain.none(),
                factors(120), A, 120));
        double smooth = boxTarget.mean(SurfaceWater.throughGracePath(layer, FINE, TARGET,
                FilterChain.gauss(300e3), factors(60), A, 60));
        // Без фільтра й з високим N маса майже вся лишається в регіоні; фільтр «розмиває» її назовні.
        assertEquals(1.0, full / direct, 0.06);
        assertTrue(smooth > 0 && smooth < 0.95 * full, "згладжене " + smooth + ", повне " + full);
    }

    @Test
    void gracePathIsLinear() {
        RegionMask a = RegionMask.of(FINE, 4, List.of(RESERVOIR));
        RegionMask b = RegionMask.of(FINE, 4,
                List.of(Polygon.of(List.<double[][]>of(ring(24, 49, 25, 49, 25, 50, 24, 50, 24, 49)))));
        double[][] fa = SurfaceWater.unitLayer(a);
        double[][] fb = SurfaceWater.unitLayer(b);
        double[][] mix = new double[fa.length][fa[0].length];
        for (int i = 0; i < mix.length; i++) {
            for (int j = 0; j < mix[i].length; j++) {
                mix[i][j] = 2 * fa[i][j] - fb[i][j];
            }
        }
        FilterChain g = FilterChain.gauss(300e3);
        double[][] pa = SurfaceWater.throughGracePath(fa, FINE, TARGET, g, factors(40), A, 40);
        double[][] pb = SurfaceWater.throughGracePath(fb, FINE, TARGET, g, factors(40), A, 40);
        double[][] pm = SurfaceWater.throughGracePath(mix, FINE, TARGET, g, factors(40), A, 40);
        for (int i = 0; i < pm.length; i++) {
            for (int j = 0; j < pm[i].length; j++) {
                assertEquals(2 * pa[i][j] - pb[i][j], pm[i][j], 1e-9 * (1 + Math.abs(pm[i][j])));
            }
        }
    }

    @Test
    void regionSeriesSumsVolumesTimesResponses() {
        Map<Reservoir, double[]> dv = Map.of(Reservoir.KAKHOVKA, new double[] {1.0, -2.0, Double.NaN},
                Reservoir.KYIV, new double[] {0.5, 0.0, 1.0});
        Map<Reservoir, Double> mmPerKm3 = Map.of(Reservoir.KAKHOVKA, 1.6, Reservoir.KYIV, 1.0);
        assertArrayEquals(new double[] {1.6 + 0.5, -3.2, Double.NaN}, SurfaceWater.regionSeries(dv, mmPerKm3), 1e-12);
        assertThrows(IllegalArgumentException.class,
                () -> SurfaceWater.regionSeries(dv, Map.of(Reservoir.KAKHOVKA, 1.6)));
    }
}
