package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ucar.ma2.Array;
import ucar.ma2.DataType;
import ucar.nc2.Attribute;
import ucar.nc2.NetcdfFile;
import ucar.nc2.NetcdfFiles;
import ucar.nc2.Variable;

class NetcdfGridWriterTest {

    @TempDir
    Path dir;

    /** Сітка 1° над Україною: 3 широти × 4 довготи. */
    private static final GeographicGrid GRID = GeographicGrid.regular(47, 50, 30, 34, 1.0);

    private static double[][] field(double shift) {
        double[][] v = new double[GRID.nlat()][GRID.nlon()];
        for (int i = 0; i < v.length; i++) {
            for (int j = 0; j < v[i].length; j++) {
                v[i][j] = shift + 10.0 * i + j + 0.25;
            }
        }
        return v;
    }

    private static GridSeries twoMonths() {
        double[][] a = field(0);
        double[][] b = field(100);
        b[1][2] = Double.NaN;
        LocalDateTime[] start = {LocalDateTime.of(2004, 1, 1, 0, 0), LocalDateTime.of(2004, 2, 1, 0, 0)};
        LocalDateTime[] end = {LocalDateTime.of(2004, 2, 1, 0, 0), LocalDateTime.of(2004, 3, 1, 0, 0)};
        return GridSeries.ofIntervals("ewh", "mm", "еквівалентна водна товща", GRID,
                start, end, new double[][][] {a, b});
    }

    @Test
    void fileIsNetcdf3With64BitOffset() throws IOException {
        Path p = dir.resolve("a.nc");
        NetcdfGridWriter.write(p, twoMonths(), "тест", "синтетичні дані");
        byte[] magic = new byte[4];
        try (InputStream in = Files.newInputStream(p)) {
            assertEquals(4, in.read(magic));
        }
        // netCDF-3 64-bit offset: «CDF» і байт версії 2 (NetCDF Classic Format Specification).
        assertArrayEquals(new byte[] {'C', 'D', 'F', 2}, magic);
    }

    @Test
    void coordinatesAndAttributesForGmt() throws IOException {
        Path p = dir.resolve("b.nc");
        NetcdfGridWriter.write(p, twoMonths(), "тест", "синтетичні дані");
        try (NetcdfFile nc = NetcdfFiles.open(p.toString())) {
            Variable lat = nc.findVariable("lat");
            Variable lon = nc.findVariable("lon");
            assertArrayEquals(GRID.latitudes(), (double[]) lat.read().copyTo1DJavaArray(), 0.0);
            assertArrayEquals(GRID.longitudes(), (double[]) lon.read().copyTo1DJavaArray(), 0.0);
            assertEquals("degrees_north", lat.findAttributeString("units", null));
            assertEquals("degrees_east", lon.findAttributeString("units", null));
            // actual_range — межі клітинок: за ними GMT визначає реєстрацію за клітинками.
            assertRange(lat.findAttribute("actual_range"), 47, 50);
            assertRange(lon.findAttribute("actual_range"), 30, 34);
            assertEquals(1, nc.getRootGroup().findAttribute("node_offset").getNumericValue().intValue());
            assertEquals("CF-1.8", nc.getRootGroup().findAttributeString("Conventions", null));
            assertEquals("тест", nc.getRootGroup().findAttributeString("title", null));
            assertEquals("синтетичні дані", nc.getRootGroup().findAttributeString("source", null));
            assertNotNull(nc.getRootGroup().findAttributeString("history", null));

            Variable z = nc.findVariable("ewh");
            assertEquals(DataType.FLOAT, z.getDataType());
            assertEquals("time lat lon", z.getDimensionsString());
            assertEquals("mm", z.findAttributeString("units", null));
            assertEquals("еквівалентна водна товща", z.findAttributeString("long_name", null));
            assertTrue(Float.isNaN(z.findAttribute("_FillValue").getNumericValue().floatValue()));
        }
    }

    private static void assertRange(Attribute a, double lo, double hi) {
        assertEquals(2, a.getLength());
        assertEquals(lo, a.getNumericValue(0).doubleValue(), 0.0);
        assertEquals(hi, a.getNumericValue(1).doubleValue(), 0.0);
    }

    @Test
    void valuesAsFloatWithNaN() throws IOException {
        Path p = dir.resolve("c.nc");
        GridSeries s = twoMonths();
        NetcdfGridWriter.write(p, s, "тест", "синтетичні дані");
        try (NetcdfFile nc = NetcdfFiles.open(p.toString())) {
            Array a = nc.findVariable("ewh").read();
            float[][][] v = (float[][][]) a.copyToNDJavaArray();
            for (int k = 0; k < 2; k++) {
                for (int i = 0; i < GRID.nlat(); i++) {
                    for (int j = 0; j < GRID.nlon(); j++) {
                        double expected = s.values()[k][i][j];
                        if (Double.isNaN(expected)) {
                            assertTrue(Float.isNaN(v[k][i][j]));
                        } else {
                            assertEquals((float) expected, v[k][i][j], 0.0f);
                        }
                    }
                }
            }
        }
    }

    @Test
    void timeIsMidpointInDaysSince2002WithBounds() throws IOException {
        Path p = dir.resolve("d.nc");
        NetcdfGridWriter.write(p, twoMonths(), "тест", "синтетичні дані");
        try (NetcdfFile nc = NetcdfFiles.open(p.toString())) {
            Variable t = nc.findVariable("time");
            assertEquals("days since 2002-01-01 00:00:00", t.findAttributeString("units", null));
            assertEquals("time_bounds", t.findAttributeString("bounds", null));
            double[] days = (double[]) t.read().copyTo1DJavaArray();
            // 2004-01-01 — це 730 діб після 2002-01-01; січень 2004 р. — 31 доба, середина 15,5;
            // лютий 2004 р. (високосний) — 29 діб, початок 761, середина 775,5.
            assertArrayEquals(new double[] {745.5, 775.5}, days, 0.0);
            double[][] b = (double[][]) nc.findVariable("time_bounds").read().copyToNDJavaArray();
            assertArrayEquals(new double[] {730, 761}, b[0], 0.0);
            assertArrayEquals(new double[] {761, 790}, b[1], 0.0);
            double[] dy = (double[]) nc.findVariable("decimal_year").read().copyTo1DJavaArray();
            assertEquals(2004 + 15.5 / 366, dy[0], 1e-12);
            assertEquals(2004 + 45.5 / 366, dy[1], 1e-12);
        }
    }

    @Test
    void valuesAreTheFirstMultiDimensionalVariable() throws IOException {
        // Змінна значень — перша з ≥ 2 вимірами (для програм, що беруть першу змінну даних).
        Path p = dir.resolve("g.nc");
        NetcdfGridWriter.write(p, twoMonths(), "тест", "синтетичні дані");
        try (NetcdfFile nc = NetcdfFiles.open(p.toString())) {
            Variable first = nc.getVariables().stream().filter(v -> v.getRank() >= 2).findFirst().orElseThrow();
            assertEquals("ewh", first.getShortName());
        }
    }

    @Test
    void staticFieldHasNoTimeDimension() throws IOException {
        Path p = dir.resolve("e.nc");
        GridSeries s = GridSeries.ofField("trend", "mm/year", "тренд", GRID, field(0));
        NetcdfGridWriter.write(p, s, "тест", "синтетичні дані");
        try (NetcdfFile nc = NetcdfFiles.open(p.toString())) {
            assertEquals("lat lon", nc.findVariable("trend").getDimensionsString());
            assertNull(nc.findVariable("time"));
        }
    }

    @Test
    void refusesToWriteIntoRawData() {
        Path p = dir.resolve("data").resolve("raw").resolve("x.nc");
        assertThrows(IllegalArgumentException.class,
                () -> NetcdfGridWriter.write(p, twoMonths(), "тест", "синтетичні дані"));
        assertTrue(Files.notExists(p));
    }

    @Test
    void gaussLegendreGridIsRejected() {
        GeographicGrid g = GeographicGrid.gaussLegendre(2);
        double[][] v = new double[g.nlat()][g.nlon()];
        assertThrows(IllegalArgumentException.class, () -> GridSeries.ofField("x", "mm", "x", g, v));
    }

    @Test
    void wrongShapeIsRejected() {
        double[][] v = new double[GRID.nlat()][GRID.nlon() + 1];
        assertThrows(IllegalArgumentException.class, () -> GridSeries.ofField("x", "mm", "x", GRID, v));
    }
}
