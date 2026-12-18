package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.geodesy.gracegw.hydro.PolygonTest.ring;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.geodesy.gracegw.io.GridSeries;
import ua.geodesy.gracegw.io.NetcdfGridReader;
import ua.geodesy.gracegw.io.NetcdfGridWriter;
import ua.geodesy.gracegw.sh.GeographicGrid;

/** Регіональні ряди вологи ґрунту ESA CCI SM з місячних файлів: одиниці, покриття, порядок місяців. */
class SatelliteSoilMoistureTest {

    /**
     * Сітка 1° з 2 × 2 клітинками в регіоні: західний і східний стовпці мають однакову площу (читач
     * netCDF потребує щонайменше двох значень на кожній осі).
     */
    private static final GeographicGrid GRID = GeographicGrid.regular(50, 52, 20, 22, 1);
    private static final NetcdfGridReader.Region REGION = new NetcdfGridReader.Region(50, 52, 20, 22);

    private static Map<String, RegionMask> masks(GeographicGrid g) {
        return Map.of("r", RegionMask.of(g, 10, List.of(Polygon.of(List.<double[][]>of(
                ring(19, 49, 23, 49, 23, 53, 19, 53, 19, 49))))));
    }

    /** Файл місяця в каталозі «рік-місяць», як у scripts/download/cci_sm.sh: значення західного і східного стовпців. */
    private static void write(Path dir, YearMonth ym, double west, double east) throws IOException {
        Path d = Files.createDirectories(dir.resolve(ym.toString()));
        GridSeries s = GridSeries.ofTimes("rzsm_1m", "m3 m-3", "Root Zone Soil Moisture at 0-1 m", GRID,
                new LocalDateTime[] {ym.atDay(1).atStartOfDay()}, new double[][][] {{{west, east}, {west, east}}});
        NetcdfGridWriter.write(d.resolve("C3S-RZSM-L3S-RZSMV-MONTHLY-" + ym.toString().replace("-", "")
                + "01000000-TCDR-v202505.0.0.nc"), s, "тест", "тест");
    }

    @Test
    void volumetricMoistureOfOneMetreBecomesMillimetres(@TempDir Path dir) throws IOException {
        write(dir, YearMonth.of(2019, 7), 0.20, 0.30);
        write(dir, YearMonth.of(2019, 6), 0.30, 0.30);
        SatelliteSoilMoisture.Series s = SatelliteSoilMoisture.read(dir, SatelliteSoilMoisture.ROOT_ZONE, REGION,
                SatelliteSoilMoistureTest::masks);
        assertEquals(List.of(YearMonth.of(2019, 6), YearMonth.of(2019, 7)), s.months(), "місяці за зростанням");
        // θ · 1 м · 1000 мм/м; клітинки однакової площі — середнє 0,25 → 250 мм.
        assertEquals(300.0, s.millimetres().get("r")[0], 1e-4);
        assertEquals(250.0, s.millimetres().get("r")[1], 1e-4);
        assertEquals(1.0, s.coverage().get("r")[1], 1e-12);
    }

    @Test
    void poorlyCoveredMonthIsMissing(@TempDir Path dir) throws IOException {
        write(dir, YearMonth.of(2010, 1), Double.NaN, 0.25);   // дані лише на половині площі
        write(dir, YearMonth.of(2010, 2), Double.NaN, Double.NaN);
        SatelliteSoilMoisture.Series s = SatelliteSoilMoisture.read(dir, SatelliteSoilMoisture.ROOT_ZONE, REGION,
                SatelliteSoilMoistureTest::masks);
        assertEquals(0.5, s.coverage().get("r")[0], 1e-12);
        assertEquals(250.0, s.millimetres().get("r")[0], 1e-4, "покриття 0,5 — на межі, значення лишається");
        assertTrue(Double.isNaN(s.millimetres().get("r")[1]));
        assertEquals(0.0, s.coverage().get("r")[1], 0.0);
    }

    @Test
    void belowThresholdCoverageGivesNaN() {
        double[][] f = {{Double.NaN, 0.25}, {Double.NaN, 0.25}};
        RegionMask m = masks(GRID).get("r");
        assertEquals(250.0, SatelliteSoilMoisture.regionalMillimetres(m, f, 0.5), 1e-9);
        assertTrue(Double.isNaN(SatelliteSoilMoisture.regionalMillimetres(m, f, 0.6)));
    }

    @Test
    void emptyDirectoryIsAnError(@TempDir Path dir) {
        assertThrows(IOException.class, () -> SatelliteSoilMoisture.read(dir, SatelliteSoilMoisture.ROOT_ZONE,
                REGION, SatelliteSoilMoistureTest::masks));
    }
}
