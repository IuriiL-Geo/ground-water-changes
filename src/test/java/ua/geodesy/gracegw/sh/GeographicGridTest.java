package ua.geodesy.gracegw.sh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Тести географічних сіток: регулярної (центри клітинок) і Гауса–Лежандра. */
class GeographicGridTest {

    private static final double TOL = 1e-12;

    @Test
    void regularGlobalGridCentresAndBounds() {
        GeographicGrid g = GeographicGrid.regular(-90, 90, -180, 180, 1.0);
        assertEquals(180, g.nlat());
        assertEquals(360, g.nlon());
        assertFalse(g.isGaussLegendre());
        assertEquals(-89.5, g.latitude(0), TOL);
        assertEquals(89.5, g.latitude(179), TOL);
        assertEquals(-179.5, g.longitude(0), TOL);
        assertEquals(179.5, g.longitude(359), TOL);
        assertEquals(-90.0, g.latSouthBound(0), TOL);
        assertEquals(-89.0, g.latNorthBound(0), TOL);
        assertEquals(-180.0, g.lonWestBound(0), TOL);
        assertEquals(-179.0, g.lonEastBound(0), TOL);
    }

    @Test
    void regionalGridOfUkraine() {
        GeographicGrid g = GeographicGrid.regular(44, 53, 22, 41, 0.5);
        assertEquals(18, g.nlat());
        assertEquals(38, g.nlon());
        assertEquals(44.25, g.latitude(0), TOL);
        assertEquals(40.75, g.longitude(37), TOL);
    }

    @Test
    void cellAreasOfGlobalGridSumToFourPi() {
        for (double step : new double[] {1.0, 0.5, 0.25}) {
            GeographicGrid g = GeographicGrid.regular(-90, 90, 0, 360, step);
            // Підсумовування Кахана: наївна сума сотень тисяч доданків сама накопичує ~10⁻¹².
            double sum = 0.0;
            double comp = 0.0;
            for (int i = 0; i < g.nlat(); i++) {
                for (int j = 0; j < g.nlon(); j++) {
                    double y = g.cellArea(i, j) - comp;
                    double t = sum + y;
                    comp = (t - sum) - y;
                    sum = t;
                }
            }
            assertEquals(4.0 * Math.PI, sum, 1e-12, "крок " + step);
        }
    }

    @Test
    void gaussLegendreGridMatchesQuadrature() {
        int n = 30;
        GeographicGrid g = GeographicGrid.gaussLegendre(n);
        GaussLegendreQuadrature q = new GaussLegendreQuadrature(n + 1);
        assertTrue(g.isGaussLegendre());
        assertEquals(n, g.gaussDegree());
        assertEquals(n + 1, g.nlat());
        assertEquals(2 * n + 2, g.nlon());
        for (int i = 0; i < g.nlat(); i++) {
            // cos θ = sin φ = tᵢ; широти зростають з півдня на північ, як і вузли.
            assertEquals(q.node(i), g.cosTheta(i), 1e-15);
            assertEquals(q.node(i), Math.sin(Math.toRadians(g.latitude(i))), 1e-14);
            assertEquals(q.weight(i), g.gaussWeight(i), 1e-15);
            double c = g.cosTheta(i);
            double s = g.sinTheta(i);
            assertEquals(1.0, c * c + s * s, 1e-15);
        }
        assertEquals(0.0, g.longitude(0), 0.0);
        assertEquals(360.0 / (2 * n + 2), g.longitude(1), TOL);
    }

    @Test
    void trigonometryOfRegularGrid() {
        GeographicGrid g = GeographicGrid.regular(-90, 90, 0, 360, 2.0);
        for (int i = 0; i < g.nlat(); i++) {
            double phi = Math.toRadians(g.latitude(i));
            assertEquals(Math.sin(phi), g.cosTheta(i), 1e-15);
            assertEquals(Math.cos(phi), g.sinTheta(i), 1e-15);
        }
    }

    @Test
    void rejectsInvalidRegularGrids() {
        // Межі не кратні кроку.
        assertThrows(IllegalArgumentException.class, () -> GeographicGrid.regular(44, 53.3, 22, 41, 0.5));
        // Широта поза [−90, 90].
        assertThrows(IllegalArgumentException.class, () -> GeographicGrid.regular(-91, 0, 0, 10, 1));
        // Довгота ширша за 360°.
        assertThrows(IllegalArgumentException.class, () -> GeographicGrid.regular(0, 10, -180, 181, 1));
        // Порожня сітка або неправильний порядок меж.
        assertThrows(IllegalArgumentException.class, () -> GeographicGrid.regular(10, 0, 0, 10, 1));
        assertThrows(IllegalArgumentException.class, () -> GeographicGrid.regular(0, 10, 0, 10, 0));
        assertThrows(IllegalArgumentException.class, () -> GeographicGrid.gaussLegendre(-1));
    }

    @Test
    void gaussGridHasNoCellBounds() {
        GeographicGrid g = GeographicGrid.gaussLegendre(4);
        assertThrows(IllegalStateException.class, () -> g.latSouthBound(0));
        assertThrows(IllegalStateException.class, () -> g.cellArea(0, 0));
        GeographicGrid r = GeographicGrid.regular(0, 10, 0, 10, 1);
        assertThrows(IllegalStateException.class, () -> r.gaussWeight(0));
    }
}
