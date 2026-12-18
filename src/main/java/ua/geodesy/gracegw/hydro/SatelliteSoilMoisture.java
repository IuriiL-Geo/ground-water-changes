package ua.geodesy.gracegw.hydro;

import static ua.geodesy.gracegw.hydro.HydroConstants.CCI_MIN_COVERAGE;
import static ua.geodesy.gracegw.hydro.HydroConstants.CCI_ROOT_ZONE_THICKNESS_M;
import static ua.geodesy.gracegw.hydro.HydroConstants.M_TO_MM;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import ua.geodesy.gracegw.io.GridSeries;
import ua.geodesy.gracegw.io.NetcdfGridReader;
import ua.geodesy.gracegw.sh.GeographicGrid;

/**
 * Супутникова волога кореневої зони ESA CCI SM / C3S (набір CDS satellite-soil-moisture, сенсор COMBINED,
 * місячні середні, 0,25°): змінна rzsm_1m — об'ємна волога шару 0–1 м, отримана експоненційним фільтром із
 * поверхневої вологи (Pasik et al., 2023, GMD 16, рівн. 1; параметр T калібровано за станціями ISMN, тож ряд
 * не залежить від моделей суші). Регіональні середні в мм шару води — для порівняння з SM 0–1 м моделей
 * ({@link ModelStorage.Component#SM_TOP}) і для варіанта GWSA із супутниковою вологою.
 *
 * <p>Файли лежать у каталогах місяців {@code рік-місяць/} (як пише scripts/download/cci_sm.sh). Місяць, де
 * дані покривають менше {@link HydroConstants#CCI_MIN_COVERAGE} площі регіону, — пропуск (NaN).
 */
public final class SatelliteSoilMoisture {

    /** Продукт CCI SM: шаблон імені файлу, змінна, товщина шару, м. */
    public record Product(String fileGlob, String variable, double thicknessM) {
    }

    /** Коренева зона 0–1 м (C3S RZSM, Pasik et al., 2023). */
    public static final Product ROOT_ZONE = new Product("C3S-RZSM-L3S-RZSMV-MONTHLY-*.nc", "rzsm_1m",
            CCI_ROOT_ZONE_THICKNESS_M);

    /** Регіональні ряди: місяці за зростанням, шар води, мм (NaN — пропуск), частка площі з даними. */
    public record Series(List<YearMonth> months, Map<String, double[]> millimetres, Map<String, double[]> coverage) {
    }

    private SatelliteSoilMoisture() {
    }

    /**
     * Середній шар води в регіоні, мм: θ (м³/м³) × 1000 мм/м × товщина 1 м, якщо дані покривають не менше
     * {@code minCoverage} площі регіону; інакше NaN.
     */
    public static double regionalMillimetres(RegionMask mask, double[][] theta, double minCoverage) {
        return regionalMillimetres(mask, theta, minCoverage, CCI_ROOT_ZONE_THICKNESS_M);
    }

    private static double regionalMillimetres(RegionMask mask, double[][] theta, double minCoverage, double thickness) {
        if (mask.coverage(theta) < minCoverage) {
            return Double.NaN;
        }
        return mask.mean(theta) * thickness * M_TO_MM;
    }

    /**
     * Читає всі місяці продукту з каталогу і осереднює по масках (будуються один раз на сітці першого файлу).
     *
     * @throws IOException якщо файлів немає, у каталозі місяця їх кілька або сітки різні
     */
    public static Series read(Path dir, Product product, NetcdfGridReader.Region region,
            Function<GeographicGrid, Map<String, RegionMask>> maskFactory) throws IOException {
        List<Path> files = files(dir, product);
        if (files.isEmpty()) {
            throw new IOException("Немає файлів " + product.fileGlob() + " у " + dir);
        }
        Map<String, RegionMask> masks = null;
        GeographicGrid grid = null;
        TreeMap<YearMonth, Map<String, double[]>> rows = new TreeMap<>();
        for (Path f : files) {
            GridSeries s = NetcdfGridReader.read(f, product.variable(), region);
            if (!s.hasTime() || s.size() != 1) {
                throw new IOException("Очікувався один місяць у " + f);
            }
            if (masks == null) {
                grid = s.grid();
                masks = maskFactory.apply(grid);
            } else if (s.grid().nlat() != grid.nlat() || s.grid().nlon() != grid.nlon()
                    || s.grid().latitude(0) != grid.latitude(0) || s.grid().longitude(0) != grid.longitude(0)) {
                throw new IOException("Інша сітка у " + f);
            }
            YearMonth ym = YearMonth.from(s.time()[0]);
            if (rows.containsKey(ym)) {
                throw new IOException("Місяць " + ym + " повторюється: " + f);
            }
            double[][] theta = s.values()[0];
            Map<String, double[]> r = new LinkedHashMap<>();
            for (Map.Entry<String, RegionMask> e : masks.entrySet()) {
                double cov = e.getValue().coverage(theta);
                r.put(e.getKey(), new double[] {regionalMillimetres(e.getValue(), theta, CCI_MIN_COVERAGE,
                        product.thicknessM()), cov});
            }
            rows.put(ym, r);
        }
        List<YearMonth> months = new ArrayList<>(rows.keySet());
        Map<String, double[]> mm = new LinkedHashMap<>();
        Map<String, double[]> cov = new LinkedHashMap<>();
        for (String name : masks.keySet()) {
            double[] v = new double[months.size()];
            double[] c = new double[months.size()];
            for (int k = 0; k < v.length; k++) {
                double[] x = rows.get(months.get(k)).get(name);
                v[k] = x[0];
                c[k] = x[1];
            }
            mm.put(name, v);
            cov.put(name, c);
        }
        return new Series(Collections.unmodifiableList(months), mm, cov);
    }

    /** Файли продукту в каталогах місяців (за іменем каталогу, тобто за часом); по одному на каталог. */
    static List<Path> files(Path dir, Product product) throws IOException {
        List<Path> monthDirs = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "[0-9][0-9][0-9][0-9]-[0-9][0-9]")) {
            ds.forEach(p -> {
                if (Files.isDirectory(p)) {
                    monthDirs.add(p);
                }
            });
        }
        monthDirs.sort(null);
        List<Path> out = new ArrayList<>();
        for (Path d : monthDirs) {
            List<Path> found = new ArrayList<>();
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(d, product.fileGlob())) {
                ds.forEach(found::add);
            }
            if (found.size() > 1) {
                throw new IOException("Кілька файлів " + product.fileGlob() + " у " + d);
            }
            out.addAll(found);
        }
        return out;
    }
}
