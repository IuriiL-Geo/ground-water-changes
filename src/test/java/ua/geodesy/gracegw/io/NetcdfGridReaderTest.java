package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.geodesy.gracegw.io.NetcdfGridReader.Region;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ucar.ma2.Array;
import ucar.ma2.DataType;
import ucar.ma2.InvalidRangeException;
import ucar.nc2.Attribute;
import ucar.nc2.write.NetcdfFormatWriter;

class NetcdfGridReaderTest {

    @TempDir
    Path dir;

    // ---------- Синтетичний «масконний» файл ----------

    /** Крок 10°: центри широт −85…85 (18), довгот lon0, lon0+10, … (36). */
    private static final double STEP = 10.0;
    private static final int NLAT = 18;
    private static final int NLON = 36;
    private static final double FILL = -99999.0;

    /** Значення в см для широти φ, довготи λ (у конвенції 0…360) і місяця k. */
    private static double cm(double lat, double lon360, int k) {
        return 0.01 * lat + 0.001 * lon360 + k;
    }

    private static double lon360(double lon) {
        return ((lon % 360) + 360) % 360;
    }

    /**
     * Пише файл, подібний до масконів JPL/CSR: lwe_thickness(time, lat, lon) у см, time у добах від
     * 2002-01-01 з time_bounds.
     *
     * @param lon0 центр першої довготи (5 — конвенція 0…360, −175 — конвенція −180…180)
     * @param descendingLat широти з півночі на південь
     * @param units одиниці lwe_thickness
     */
    private Path masconLike(String name, double lon0, boolean descendingLat, String units)
            throws IOException, InvalidRangeException {
        return masconLike(name, lon0, descendingLat, units, "units");
    }

    /** Те саме з довільною назвою атрибута одиниць (у масконах CSR — «Units»). */
    private Path masconLike(String name, double lon0, boolean descendingLat, String units, String unitsAttr)
            throws IOException, InvalidRangeException {
        Path p = dir.resolve(name);
        double[] lat = new double[NLAT];
        for (int i = 0; i < NLAT; i++) {
            double c = -85 + STEP * i;
            lat[descendingLat ? NLAT - 1 - i : i] = c;
        }
        double[] lon = new double[NLON];
        for (int j = 0; j < NLON; j++) {
            lon[j] = lon0 + STEP * j;
        }
        // Січень і лютий 2004 р.: [730, 761) і [761, 790) діб від 2002-01-01.
        double[][] tb = {{730, 761}, {761, 790}};
        double[] t = {745.5, 775.5};
        double[][][] v = new double[2][NLAT][NLON];
        for (int k = 0; k < 2; k++) {
            for (int i = 0; i < NLAT; i++) {
                for (int j = 0; j < NLON; j++) {
                    v[k][i][j] = cm(lat[i], lon360(lon[j]), k);
                }
            }
        }
        v[1][0][0] = FILL;

        NetcdfFormatWriter.Builder b = NetcdfFormatWriter.createNewNetcdf3(p.toString());
        b.addDimension("lat", NLAT);
        b.addDimension("lon", NLON);
        b.addDimension("time", 2);
        b.addDimension("bounds", 2);
        b.addVariable("lat", DataType.DOUBLE, "lat").addAttribute(new Attribute("units", "degrees_north"));
        b.addVariable("lon", DataType.DOUBLE, "lon").addAttribute(new Attribute("units", "degrees_east"));
        b.addVariable("time", DataType.DOUBLE, "time")
                .addAttribute(new Attribute(unitsAttr, "days since 2002-01-01T00:00:00Z"))
                .addAttribute(new Attribute("bounds", "time_bounds"));
        b.addVariable("time_bounds", DataType.DOUBLE, "time bounds");
        b.addVariable("lwe_thickness", DataType.DOUBLE, "time lat lon")
                .addAttribute(new Attribute(unitsAttr, units))
                .addAttribute(new Attribute("_FillValue", FILL));
        try (NetcdfFormatWriter w = b.build()) {
            w.write("lat", Array.makeFromJavaArray(lat));
            w.write("lon", Array.makeFromJavaArray(lon));
            w.write("time", Array.makeFromJavaArray(t));
            w.write("time_bounds", Array.makeFromJavaArray(tb));
            w.write("lwe_thickness", Array.makeFromJavaArray(v));
        }
        return p;
    }

    private static void assertValues(GridSeries s, double scale) {
        GeographicGrid g = s.grid();
        for (int k = 0; k < s.size(); k++) {
            for (int i = 0; i < g.nlat(); i++) {
                for (int j = 0; j < g.nlon(); j++) {
                    double expected = scale * cm(g.latitude(i), lon360(g.longitude(j)), k);
                    assertEquals(expected, s.values()[k][i][j], 1e-9, "k=" + k + " i=" + i + " j=" + j);
                }
            }
        }
    }

    // ---------- Тести ----------

    @Test
    void regionAcrossZeroMeridianFrom0to360File() throws Exception {
        Path p = masconLike("m.nc", 5, false, "cm");
        GridSeries s = NetcdfGridReader.readEwh(p, "lwe_thickness", new Region(40, 60, -20, 20));
        GeographicGrid g = s.grid();
        assertArrayEquals(new double[] {45, 55}, g.latitudes(), 1e-12);
        assertArrayEquals(new double[] {-15, -5, 5, 15}, g.longitudes(), 1e-12);
        assertEquals(40, g.latSouthBound(0), 1e-12);
        assertEquals(20, g.lonEastBound(g.nlon() - 1), 1e-12);
        assertEquals("mm", s.units());
        assertValues(s, 10.0);
    }

    @Test
    void ukraineFrom0to360File() throws Exception {
        Path p = masconLike("m.nc", 5, false, "cm");
        GridSeries s = NetcdfGridReader.readEwh(p, "lwe_thickness", new Region(40, 60, 20, 40));
        assertArrayEquals(new double[] {25, 35}, s.grid().longitudes(), 1e-12);
        assertValues(s, 10.0);
    }

    @Test
    void ukraineFromMinus180to180File() throws Exception {
        Path p = masconLike("m.nc", -175, false, "cm");
        GridSeries s = NetcdfGridReader.readEwh(p, "lwe_thickness", new Region(40, 60, 20, 40));
        assertArrayEquals(new double[] {25, 35}, s.grid().longitudes(), 1e-12);
        assertValues(s, 10.0);
    }

    @Test
    void regionAcrossDatelineFromMinus180to180File() throws Exception {
        Path p = masconLike("m.nc", -175, false, "cm");
        GridSeries s = NetcdfGridReader.readEwh(p, "lwe_thickness", new Region(40, 60, 160, 200));
        assertArrayEquals(new double[] {165, 175, 185, 195}, s.grid().longitudes(), 1e-12);
        assertValues(s, 10.0);
    }

    @Test
    void descendingLatitudesAreFlipped() throws Exception {
        Path p = masconLike("m.nc", 5, true, "cm");
        GridSeries s = NetcdfGridReader.readEwh(p, "lwe_thickness", new Region(-90, 90, 0, 360));
        assertEquals(NLAT, s.grid().nlat());
        assertEquals(NLON, s.grid().nlon());
        assertEquals(-85, s.grid().latitude(0), 1e-12);
        // Заповнювач у файлі — у першому рядку файлу, тобто на крайній північній широті.
        assertTrue(Double.isNaN(s.values()[1][NLAT - 1][0]));
        s.values()[1][NLAT - 1][0] = 10.0 * cm(85, 5, 1);
        assertValues(s, 10.0);
    }

    @Test
    void fillValueBecomesNaN() throws Exception {
        Path p = masconLike("m.nc", 5, false, "cm");
        GridSeries s = NetcdfGridReader.readEwh(p, "lwe_thickness", new Region(-90, -80, 0, 10));
        assertTrue(Double.isNaN(s.values()[1][0][0]));
        assertFalse(Double.isNaN(s.values()[0][0][0]));
    }

    @Test
    void metresAndMillimetresAreConverted() throws Exception {
        Region r = new Region(40, 60, 20, 40);
        assertValues(NetcdfGridReader.readEwh(masconLike("a.nc", 5, false, "m"), "lwe_thickness", r), 1000.0);
        assertValues(NetcdfGridReader.readEwh(masconLike("b.nc", 5, false, "mm"), "lwe_thickness", r), 1.0);
    }

    @Test
    void unknownUnitsAreRejectedForEwhButKeptForRaw() throws Exception {
        Path p = masconLike("m.nc", 5, false, "furlong");
        Region r = new Region(40, 60, 20, 40);
        assertThrows(IOException.class, () -> NetcdfGridReader.readEwh(p, "lwe_thickness", r));
        GridSeries raw = NetcdfGridReader.read(p, "lwe_thickness", r);
        assertEquals("furlong", raw.units());
        assertValues(raw, 1.0);
    }

    @Test
    void unitsAttributeNameIsCaseInsensitiveAsInCsrMascons() throws Exception {
        Path p = masconLike("csr.nc", 5, false, "cm", "Units");
        GridSeries s = NetcdfGridReader.readEwh(p, "lwe_thickness", new Region(40, 60, 20, 40));
        assertEquals("mm", s.units());
        assertValues(s, 10.0);
        assertEquals(LocalDateTime.of(2004, 1, 16, 12, 0), s.time()[0]);
    }

    @Test
    void timeIsMidpointOfBounds() throws Exception {
        Path p = masconLike("m.nc", 5, false, "cm");
        GridSeries s = NetcdfGridReader.readEwh(p, "lwe_thickness", new Region(40, 60, 20, 40));
        assertTrue(s.hasBounds());
        assertEquals(LocalDateTime.of(2004, 1, 1, 0, 0), s.start()[0]);
        assertEquals(LocalDateTime.of(2004, 2, 1, 0, 0), s.end()[0]);
        assertEquals(LocalDateTime.of(2004, 1, 16, 12, 0), s.time()[0]);
        assertEquals(LocalDateTime.of(2004, 2, 15, 12, 0), s.time()[1]);
    }

    /**
     * Як drad.12mgrid_512.nc ICE-6G_D: осі float32 з кроком 0,2° (широти 89,9…−89,9, довготи 0…359,8).
     * Похибка округлення float біля 256° (≈ 1,5·10⁻⁵) більша за відносний допуск кроку, але вісь рівномірна.
     */
    @Test
    void float32AxesWithRoundingAreAccepted() throws Exception {
        int nlat = 900;
        int nlon = 1800;
        float[] lat = new float[nlat];
        for (int i = 0; i < nlat; i++) {
            lat[i] = (float) (89.9 - 0.2 * i);
        }
        float[] lon = new float[nlon];
        for (int j = 0; j < nlon; j++) {
            lon[j] = (float) (0.2 * j);
        }
        float[][] v = new float[nlat][nlon];
        for (int i = 0; i < nlat; i++) {
            for (int j = 0; j < nlon; j++) {
                v[i][j] = (float) (0.1 * lat[i] + 0.01 * lon[j]);
            }
        }
        Path p = dir.resolve("drad.nc");
        NetcdfFormatWriter.Builder b = NetcdfFormatWriter.createNewNetcdf3(p.toString());
        b.addDimension("Lon", nlon);
        b.addDimension("Lat", nlat);
        b.addVariable("Lon", DataType.FLOAT, "Lon").addAttribute(new Attribute("units", "degrees_east"));
        b.addVariable("Lat", DataType.FLOAT, "Lat").addAttribute(new Attribute("units", "degrees_north"));
        b.addVariable("Drad_250", DataType.FLOAT, "Lat Lon").addAttribute(new Attribute("units", "mm/yr"));
        try (NetcdfFormatWriter w = b.build()) {
            w.write("Lon", Array.makeFromJavaArray(lon));
            w.write("Lat", Array.makeFromJavaArray(lat));
            w.write("Drad_250", Array.makeFromJavaArray(v));
        }
        GridSeries s = NetcdfGridReader.read(p, "Drad_250", new Region(42, 59, 15, 43));
        GeographicGrid g = s.grid();
        assertEquals(0.2, g.longitude(1) - g.longitude(0), 1e-9);
        for (int i = 0; i < g.nlat(); i += 17) {
            for (int j = 0; j < g.nlon(); j += 23) {
                assertEquals(0.1 * g.latitude(i) + 0.01 * g.longitude(j), s.values()[0][i][j], 1e-4);
            }
        }
        // Довготи понад 256° (там, де похибка float більша за допуск кроку).
        GridSeries w = NetcdfGridReader.read(p, "Drad_250", new Region(42, 59, 250, 270));
        assertEquals(0.01 * w.grid().longitude(0), w.values()[0][0][0] - 0.1 * w.grid().latitude(0), 1e-4);
    }

    @Test
    void emptyRegionIsAnError() throws Exception {
        Path p = masconLike("m.nc", 5, false, "cm");
        assertThrows(IllegalArgumentException.class,
                () -> NetcdfGridReader.readEwh(p, "lwe_thickness", new Region(41, 44, 20, 40)));
    }

    @Test
    void missingVariableIsAnError() throws Exception {
        Path p = masconLike("m.nc", 5, false, "cm");
        assertThrows(IOException.class,
                () -> NetcdfGridReader.readEwh(p, "ewh", new Region(40, 60, 20, 40)));
    }

    @Test
    void roundTripWithWriter() throws IOException {
        GeographicGrid g = GeographicGrid.regular(44, 53, 22, 41, 0.5);
        double[][][] v = new double[2][g.nlat()][g.nlon()];
        for (int k = 0; k < 2; k++) {
            for (int i = 0; i < g.nlat(); i++) {
                for (int j = 0; j < g.nlon(); j++) {
                    v[k][i][j] = 100 * k + i - 0.5 * j;
                }
            }
        }
        v[0][3][4] = Double.NaN;
        LocalDateTime[] start = {LocalDateTime.of(2010, 6, 1, 0, 0), LocalDateTime.of(2010, 7, 1, 0, 0)};
        LocalDateTime[] end = {LocalDateTime.of(2010, 7, 1, 0, 0), LocalDateTime.of(2010, 8, 1, 0, 0)};
        GridSeries s = GridSeries.ofIntervals("ewh", "mm", "EWH", g, start, end, v);
        Path p = dir.resolve("rt.nc");
        NetcdfGridWriter.write(p, s, "тест", "тест");

        GridSeries r = NetcdfGridReader.readEwh(p, "ewh", new Region(44, 53, 22, 41));
        assertArrayEquals(g.latitudes(), r.grid().latitudes(), 1e-12);
        assertArrayEquals(g.longitudes(), r.grid().longitudes(), 1e-12);
        assertArrayEquals(start, r.start());
        assertArrayEquals(end, r.end());
        assertArrayEquals(s.time(), r.time());
        for (int k = 0; k < 2; k++) {
            for (int i = 0; i < g.nlat(); i++) {
                assertArrayEquals(v[k][i], r.values()[k][i], 0.0);
            }
        }

        GridSeries f = GridSeries.ofField("trend", "mm/year", "тренд", g, v[1]);
        Path q = dir.resolve("rt2.nc");
        NetcdfGridWriter.write(q, f, "тест", "тест");
        GridSeries rf = NetcdfGridReader.read(q, "trend", new Region(44, 53, 22, 41));
        assertFalse(rf.hasTime());
        assertEquals("mm/year", rf.units());
        assertArrayEquals(v[1][5], rf.values()[0][5], 0.0);
    }
}
