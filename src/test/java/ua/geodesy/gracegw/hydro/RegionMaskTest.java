package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.geodesy.gracegw.hydro.PolygonTest.ring;

import java.util.List;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.sh.GeographicGrid;

/** Маска регіону на регулярній сітці: частки клітинок, площа, зважене середнє, перетин. */
class RegionMaskTest {

    private static final double R = HydroConstants.EARTH_MEAN_RADIUS;

    private static Polygon rect(double w, double e, double s, double n) {
        return Polygon.of(List.<double[][]>of(ring(w, s, e, s, e, n, w, n, w, s)));
    }

    @Test
    void halfCellFraction() {
        GeographicGrid g = GeographicGrid.regular(0, 0.5, 0, 0.5, 0.5);
        RegionMask m = RegionMask.of(g, 10, List.of(rect(-10, 0.25, -10, 10)));
        assertEquals(0.5, m.fraction(0, 0), 1e-12);
    }

    @Test
    void latitudeWeightingInsideCell() {
        // Нижня половина клітинки 60…61° пн. ш. ширша за верхню: частка = (sin 60,5 − sin 60)/(sin 61 − sin 60).
        GeographicGrid g = GeographicGrid.regular(60, 61, 0, 1, 1);
        RegionMask m = RegionMask.of(g, 10, List.of(rect(-5, 5, 50, 60.5)));
        double s0 = Math.sin(Math.toRadians(60));
        double expect = (Math.sin(Math.toRadians(60.5)) - s0) / (Math.sin(Math.toRadians(61)) - s0);
        assertEquals(expect, m.fraction(0, 0), 1e-12);
    }

    @Test
    void areaOfAlignedSphericalRectangle() {
        GeographicGrid g = GeographicGrid.regular(40, 56, 20, 44, 0.5);
        RegionMask m = RegionMask.of(g, 10, List.of(rect(22, 41, 44, 53)));
        double expect = R * R * (Math.sin(Math.toRadians(53)) - Math.sin(Math.toRadians(44))) * Math.toRadians(19);
        assertEquals(expect, m.area(), 1e-12 * expect);
        assertEquals(0.0, m.fraction(0, 0));
        assertEquals(1.0, m.fraction(20, 20));
    }

    @Test
    void coverageIsAreaShareOfValidCells() {
        // Регіон — дві клітинки однакової широти; одна без даних: покриття 1/2.
        GeographicGrid g = GeographicGrid.regular(50, 51, 20, 22, 1);
        RegionMask m = RegionMask.of(g, 10, List.of(rect(19, 23, 49, 52)));
        assertEquals(1.0, m.coverage(new double[][] {{1.0, 2.0}}), 1e-12);
        assertEquals(0.5, m.coverage(new double[][] {{1.0, Double.NaN}}), 1e-12);
        assertEquals(0.0, m.coverage(new double[][] {{Double.NaN, Double.NaN}}), 0.0);
    }

    @Test
    void meanOfConstantAndLinearFields() {
        GeographicGrid g = GeographicGrid.regular(40, 56, 20, 44, 0.5);
        RegionMask m = RegionMask.of(g, 10, List.of(rect(22.2, 40.9, 44.1, 52.7)));
        double[][] c = new double[g.nlat()][g.nlon()];
        double[][] lon = new double[g.nlat()][g.nlon()];
        for (int i = 0; i < g.nlat(); i++) {
            for (int j = 0; j < g.nlon(); j++) {
                c[i][j] = 7.5;
                lon[i][j] = g.longitude(j);
            }
        }
        assertEquals(7.5, m.mean(c), 1e-12);
        // Поле, лінійне за довготою: середнє близьке до середини діапазону (частки на краях симетричні не точно).
        assertEquals(0.5 * (22.2 + 40.9), m.mean(lon), 0.05);
        // NaN (немає даних моделі) пропускаються, ваги нормуються заново.
        c[20][20] = Double.NaN;
        assertEquals(7.5, m.mean(c), 1e-12);
    }

    @Test
    void intersectionOfUnions() {
        GeographicGrid g = GeographicGrid.regular(40, 56, 20, 44, 0.5);
        Polygon a = rect(22, 30, 44, 50);
        Polygon b = rect(26, 41, 46, 53);
        RegionMask both = RegionMask.of(g, 10, List.of(a), List.of(b));
        RegionMask expect = RegionMask.of(g, 10, List.of(rect(26, 30, 46, 50)));
        assertEquals(expect.area(), both.area(), 1e-9 * expect.area());
        // Об'єднання двох полігонів однієї групи: площа = A + B − перетин.
        RegionMask union = RegionMask.of(g, 10, List.of(a, b));
        double ua = RegionMask.of(g, 10, List.of(a)).area() + RegionMask.of(g, 10, List.of(b)).area() - expect.area();
        assertEquals(ua, union.area(), 1e-9 * ua);
    }

    @Test
    void gridInZeroTo360Convention() {
        GeographicGrid g = GeographicGrid.regular(-1, 1, 350, 370, 1);
        RegionMask m = RegionMask.of(g, 10, List.of(rect(-5, 5, -10, 10)));
        assertEquals(1.0, m.fraction(0, 7), 1e-12);    // 357,5°
        assertEquals(1.0, m.fraction(0, 12), 1e-12);   // 362,5° = 2,5°
        assertEquals(0.0, m.fraction(0, 2), 1e-12);    // 352,5°
        assertTrue(m.area() > 0);
    }

    @Test
    void rejectsBadArguments() {
        GeographicGrid g = GeographicGrid.regular(0, 1, 0, 1, 0.5);
        assertThrows(IllegalArgumentException.class, () -> RegionMask.of(g, 0, List.of(rect(0, 1, 0, 1))));
        assertThrows(IllegalArgumentException.class, () -> RegionMask.of(g, 10));
        assertThrows(IllegalArgumentException.class,
                () -> RegionMask.of(GeographicGrid.gaussLegendre(4), 10, List.of(rect(0, 1, 0, 1))));
        RegionMask m = RegionMask.of(g, 10, List.of(rect(0, 1, 0, 1)));
        assertThrows(IllegalArgumentException.class, () -> m.mean(new double[1][1]));
    }
}
