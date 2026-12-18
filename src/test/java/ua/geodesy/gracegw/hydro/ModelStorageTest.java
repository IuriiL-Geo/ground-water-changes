package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.geodesy.gracegw.hydro.PolygonTest.ring;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.ReferencePeriod;
import ua.geodesy.gracegw.sh.GeographicGrid;

/** Регіональні ряди запасів моделі: середні по масках, аномалії відносно опорного періоду, узгодження місяців. */
class ModelStorageTest {

    private static final GeographicGrid GRID = GeographicGrid.regular(44, 54, 22, 42, 1);
    private static final ReferencePeriod REF = new ReferencePeriod(2004.0, 2009.999);

    private static Map<String, RegionMask> masks() {
        Map<String, RegionMask> m = new LinkedHashMap<>();
        m.put("west", RegionMask.of(GRID, 4, List.<Polygon>of(Polygon.of(List.<double[][]>of(
                ring(22, 44, 32, 44, 32, 54, 22, 54, 22, 44))))));
        m.put("east", RegionMask.of(GRID, 4, List.<Polygon>of(Polygon.of(List.<double[][]>of(
                ring(32, 44, 42, 44, 42, 54, 32, 54, 32, 44))))));
        return m;
    }

    /** Поле: значення a на заході й b на сході. */
    private static double[][] field(double a, double b) {
        double[][] f = new double[GRID.nlat()][GRID.nlon()];
        for (int i = 0; i < GRID.nlat(); i++) {
            for (int j = 0; j < GRID.nlon(); j++) {
                f[i][j] = GRID.longitude(j) < 32 ? a : b;
            }
        }
        return f;
    }

    /** Місяці 2003-01 … 2010-12 з SM = 100 + 10·sin(2πt) на заході й 200 на сході, SWE = 1, CWS = 0,1, SM 0–1 м = 0,6·SM. */
    private static ModelStorage sample() {
        ModelStorage.Builder b = ModelStorage.builder(LandModel.NOAH, masks());
        for (YearMonth ym = YearMonth.of(2003, 1); !ym.isAfter(YearMonth.of(2010, 12)); ym = ym.plusMonths(1)) {
            double t = ModelStorage.midMonth(ym);
            double sm = 100 + 10 * Math.sin(2 * Math.PI * t);
            double[][] smF = field(sm, 200);
            double[][] swe = field(1, 1);
            double[][] cws = field(0.1, 0.1);
            double[][] tws = field(sm + 1.1, 201.1);
            double[][] top = field(0.6 * sm, 120);   // SM 0–1 м: 60 % профілю
            b.add(ym, new LandModel.Components(smF, swe, cws, tws, top));
        }
        return b.build();
    }

    @Test
    void regionalMeansPerComponent() {
        ModelStorage s = sample();
        assertEquals(96, s.months().size());
        assertEquals(200.0, s.series("east", ModelStorage.Component.SM)[5], 1e-9);
        double t = s.decimalYears()[5];
        assertEquals(100 + 10 * Math.sin(2 * Math.PI * t), s.series("west", ModelStorage.Component.SM)[5], 1e-9);
        assertEquals(1.1 + s.series("west", ModelStorage.Component.SM)[5],
                s.series("west", ModelStorage.Component.TWS)[5], 1e-9);
        assertEquals(2003 + 0.5 / 12, s.decimalYears()[0], 2e-3, "середина січня");
        assertEquals(120.0, s.series("east", ModelStorage.Component.SM_TOP)[5], 1e-9);
        assertEquals(0.6 * s.series("west", ModelStorage.Component.SM)[5],
                s.series("west", ModelStorage.Component.SM_TOP)[5], 1e-9);
    }

    @Test
    void anomaliesHaveZeroMeanOverReferencePeriod() {
        ModelStorage a = sample().anomalies(REF);
        for (String r : List.of("west", "east")) {
            for (ModelStorage.Component c : ModelStorage.Component.values()) {
                double sum = 0;
                int n = 0;
                double[] x = a.series(r, c);
                for (int k = 0; k < x.length; k++) {
                    if (REF.contains(a.decimalYears()[k])) {
                        sum += x[k];
                        n++;
                    }
                }
                assertEquals(72, n);
                assertEquals(0.0, sum / n, 1e-9, r + " " + c);
            }
        }
        assertEquals(0.0, a.series("east", ModelStorage.Component.SM)[0], 1e-9);
    }

    @Test
    void alignToOtherMonths() {
        ModelStorage s = sample();
        List<YearMonth> want = new ArrayList<>(List.of(YearMonth.of(2002, 12), YearMonth.of(2004, 3),
                YearMonth.of(2010, 12), YearMonth.of(2011, 1)));
        double[] x = s.aligned("east", ModelStorage.Component.SM, want);
        assertTrue(Double.isNaN(x[0]));
        assertEquals(200.0, x[1], 1e-9);
        assertEquals(200.0, x[2], 1e-9);
        assertTrue(Double.isNaN(x[3]));
    }

    @Test
    void builderReportsKnownMonths() {
        ModelStorage.Builder b = ModelStorage.builder(LandModel.NOAH, masks());
        double[][] f = field(1, 1);
        b.add(YearMonth.of(2019, 4), new LandModel.Components(f, f, f, f));
        assertTrue(b.contains(YearMonth.of(2019, 4)));
        assertTrue(!b.contains(YearMonth.of(2019, 5)));
    }

    @Test
    void era5FileNamesWithMonthsAreAccepted() throws java.io.IOException {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("era5");
        for (String n : List.of("era5land_monthly_2019.nc", "era5land_monthly_2019_04.nc",
                "era5land_monthly_2026_01-02-03.nc", "SOURCE.txt", "other_2019.nc")) {
            java.nio.file.Files.createFile(dir.resolve(n));
        }
        List<String> names = LandModel.ERA5LAND.files(dir).stream().map(p -> p.getFileName().toString()).toList();
        // Повний рік іде перед частковим файлом того самого року: його місяці читаються першими.
        assertEquals(List.of("era5land_monthly_2019.nc", "era5land_monthly_2019_04.nc",
                "era5land_monthly_2026_01-02-03.nc"), names);
    }

    @Test
    void errors() {
        ModelStorage.Builder b = ModelStorage.builder(LandModel.NOAH, masks());
        double[][] f = field(1, 1);
        b.add(YearMonth.of(2005, 1), new LandModel.Components(f, f, f, f));
        assertThrows(IllegalArgumentException.class,
                () -> b.add(YearMonth.of(2005, 1), new LandModel.Components(f, f, f, f)), "повтор місяця");
        ModelStorage s = b.build();
        assertThrows(IllegalArgumentException.class, () -> s.series("north", ModelStorage.Component.SM));
        assertThrows(IllegalStateException.class, () -> s.anomalies(new ReferencePeriod(1990, 1991)));
    }
}
