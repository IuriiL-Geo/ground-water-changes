package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.io.GridSeries;
import ua.geodesy.gracegw.io.NetcdfGridWriter;
import ua.geodesy.gracegw.sh.GeographicGrid;

/**
 * Перевірки модуля hydro на справжніх даних: маски України й басейнів на сітці 0,5°.
 * Запуск: {@code ./mvnw test -Dtest=HydroIT}; без даних тест пропускається. Маски записує в
 * {@code data/processed/hydro/masks/} (netCDF-3 для GMT), площі — в {@code areas.txt}.
 */
class HydroIT {

    static final Path NATURAL_EARTH = Path.of(
            "data/raw/boundaries/ne_10m_admin_0_countries_ukr/ne_10m_admin_0_countries_ukr.shp");
    static final Path HYDROBASINS = Path.of("data/raw/hydrobasins/hybas_eu_lev08_v1c/hybas_eu_lev08_v1c.shp");
    static final Path OUT = Path.of("data/processed/hydro");

    /** Сітка 0,5° масконів JPL, що вміщує всі басейни (Дніпро — до 56,5° пн. ш., Тиса — від 17° сх. д.). */
    static final GeographicGrid GRID = GeographicGrid.regular(43, 58, 16, 42, 0.5);

    /** Площа України, км² (Державна служба статистики України; разом з АР Крим і Севастополем). */
    private static final double UKRAINE_AREA_KM2 = 603_628;

    /** Площі водозборів у створах за атрибутом UP_AREA HydroBASINS, км² (див. {@link Basin}). */
    private static final Map<Basin, Double> UP_AREA_KM2 = Map.of(Basin.DNIPRO, 509_824.0,
            Basin.SOUTHERN_BUG, 63_569.0, Basin.DNIESTER, 73_158.0, Basin.SIVERSKYI_DONETS, 98_720.0,
            Basin.WESTERN_BUG, 38_675.0, Basin.TISZA, 154_073.0);

    private static final double KM2 = 1e6;

    @Test
    void masksOfUkraineAndBasins() throws IOException {
        assumeTrue(Files.exists(NATURAL_EARTH) && Files.exists(HYDROBASINS), "немає меж (scripts/download/boundaries.sh)");
        long t0 = System.nanoTime();
        Map<String, RegionMask> masks = StudyRegions.masks(GRID, NATURAL_EARTH, HYDROBASINS,
                HydroConstants.MASK_SUBDIVISIONS);
        double seconds = (System.nanoTime() - t0) * 1e-9;

        Path dir = OUT.resolve("masks");
        Files.createDirectories(dir);
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve("areas.txt"), StandardCharsets.UTF_8))) {
            w.printf(Locale.ROOT, "# Площі масок на сітці 0,5° (%d×%d підточок), км²; час побудови %.1f с%n",
                    HydroConstants.MASK_SUBDIVISIONS, HydroConstants.MASK_SUBDIVISIONS, seconds);
            w.println("# маска площа_км2 довідкова_км2 відхилення_%");
            for (Map.Entry<String, RegionMask> e : masks.entrySet()) {
                double area = e.getValue().area() / KM2;
                Double ref = reference(e.getKey());
                w.printf(Locale.ROOT, "%-24s %10.0f %10s %7s%n", e.getKey(), area,
                        ref == null ? "-" : String.format(Locale.ROOT, "%.0f", ref),
                        ref == null ? "-" : String.format(Locale.ROOT, "%.2f", 100 * (area - ref) / ref));
                NetcdfGridWriter.write(dir.resolve(e.getKey() + ".nc"),
                        GridSeries.ofField("mask", "1", "частка площі клітинки в регіоні " + e.getKey(), GRID,
                                e.getValue().fractions()),
                        "Маска регіону " + e.getKey(), "Natural Earth 10m admin-0 (UKR), HydroBASINS v1c lev08");
                System.out.printf(Locale.ROOT, "%-24s %10.0f км²%n", e.getKey(), area);
            }
        }
        double ua = masks.get(StudyRegions.UKRAINE).area() / KM2;
        assertEquals(UKRAINE_AREA_KM2, ua, 0.02 * UKRAINE_AREA_KM2, "площа України");
        for (Basin b : Basin.values()) {
            double a = masks.get(b.code()).area() / KM2;
            assertEquals(UP_AREA_KM2.get(b), a, 0.02 * UP_AREA_KM2.get(b), "площа басейну " + b.title());
        }
    }

    private static Double reference(String key) {
        if (key.equals(StudyRegions.UKRAINE)) {
            return UKRAINE_AREA_KM2;
        }
        for (Basin b : Basin.values()) {
            if (key.equals(b.code())) {
                return UP_AREA_KM2.get(b);
            }
        }
        return null;
    }
}
