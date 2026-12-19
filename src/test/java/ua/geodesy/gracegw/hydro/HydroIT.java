package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.hipparchus.stat.correlation.PearsonsCorrelation;
import org.hipparchus.stat.regression.OLSMultipleLinearRegression;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.CorrectedSeries;
import ua.geodesy.gracegw.corr.LoveNumbers;
import ua.geodesy.gracegw.corr.RawCorrectedSeries;
import ua.geodesy.gracegw.filter.DdkFilter;
import ua.geodesy.gracegw.filter.FilterChain;
import ua.geodesy.gracegw.io.GridSeries;
import ua.geodesy.gracegw.io.NetcdfGridReader;
import ua.geodesy.gracegw.io.NetcdfGridWriter;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ua.geodesy.gracegw.sh.ShSynthesis;

/**
 * Перевірки модуля hydro на справжніх даних: маски України й басейнів на сітці 0,5°; регіональні ряди
 * моделей суші GLDAS-2.1 (Noah, CLSM, VIC) і ERA5-Land та їхня узгодженість з TWSA GRACE.
 * Запуск: {@code ./mvnw test -Dtest=HydroIT}; без даних тест пропускається. Маски записує в
 * {@code data/processed/hydro/masks/} (netCDF-3 для GMT), площі — в {@code areas.txt}, ряди моделей —
 * у {@code model_<МОДЕЛЬ>.txt}.
 */
class HydroIT {

    static final Path NATURAL_EARTH = Path.of(
            "data/raw/boundaries/ne_10m_admin_0_countries_ukr/ne_10m_admin_0_countries_ukr.shp");
    static final Path HYDROBASINS = Path.of("data/raw/hydrobasins/hybas_eu_lev08_v1c/hybas_eu_lev08_v1c.shp");
    /** Області Natural Earth admin-1 (необов'язково: без файлу маски груп областей не будуються). */
    static final Path ADMIN1 = Path.of(
            "data/raw/boundaries_admin1/ne_10m_admin_1_states_provinces/ne_10m_admin_1_states_provinces.shp");
    static final Path OUT = Path.of("data/processed/hydro");

    /** Сітка 0,5° масконів JPL, що вміщує всі басейни (Дніпро — до 56,5° пн. ш., Тиса — від 17° сх. д.). */
    static final GeographicGrid GRID = GeographicGrid.regular(43, 58, 16, 42, 0.5);

    /** Площа України, км² (Державна служба статистики України; разом з АР Крим і Севастополем). */
    private static final double UKRAINE_AREA_KM2 = 603_628;

    /** Площі водозборів у створах за атрибутом UP_AREA HydroBASINS, км² (див. {@link Basin}). */
    private static final Map<Basin, Double> UP_AREA_KM2 = Map.of(Basin.DNIPRO, 509_824.0,
            Basin.SOUTHERN_BUG, 63_569.0, Basin.DNIESTER, 73_158.0, Basin.SIVERSKYI_DONETS, 98_720.0,
            Basin.WESTERN_BUG, 38_675.0, Basin.TISZA, 154_073.0);

    /**
     * Площі груп областей, км² (Державна служба статистики України: Вінницька 26 513, Кіровоградська 24 588,
     * Черкаська 20 900, Полтавська 28 748, Дніпропетровська 31 914; Одеська 33 310, Миколаївська 24 598,
     * Херсонська 28 461, Запорізька 27 180; АР Крим 26 081, м. Севастополь 864).
     */
    private static final Map<String, Double> GROUP_AREA_KM2 = Map.of(StudyRegions.CENTRAL, 132_663.0,
            StudyRegions.SOUTH, 113_549.0, StudyRegions.SOUTH_CRIMEA, 140_494.0);

    /**
     * Допуск площ груп областей. Полігони Natural Earth 1:10m для Миколаївської і Херсонської областей на
     * 5,4 і 8,3 % менші за офіційні площі (перетин з кордоном admin-0 нічого не відтинає). Найімовірніше,
     * офіційні площі містять внутрішні води (лимани, Сиваш, Каховське водосховище), яких у полігонах немає.
     * Для масок GRACE ця різниця несуттєва.
     */
    private static final double GROUP_AREA_TOLERANCE = 0.05;

    private static final double KM2 = 1e6;

    /** Файл областей, якщо він є, інакше null. */
    static Path admin1() {
        return Files.exists(ADMIN1) ? ADMIN1 : null;
    }

    @Test
    void masksOfUkraineAndBasins() throws IOException {
        assumeTrue(Files.exists(NATURAL_EARTH) && Files.exists(HYDROBASINS), "немає меж (scripts/download/boundaries.sh)");
        long t0 = System.nanoTime();
        Map<String, RegionMask> masks = StudyRegions.masks(GRID, NATURAL_EARTH, HYDROBASINS, admin1(),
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
                        "Маска регіону " + e.getKey(), "Natural Earth 10m admin-0 (UKR), admin-1, HydroBASINS v1c lev08");
                System.out.printf(Locale.ROOT, "%-24s %10.0f км²%n", e.getKey(), area);
            }
        }
        double ua = masks.get(StudyRegions.UKRAINE).area() / KM2;
        assertEquals(UKRAINE_AREA_KM2, ua, 0.02 * UKRAINE_AREA_KM2, "площа України");
        for (Basin b : Basin.values()) {
            double a = masks.get(b.code()).area() / KM2;
            assertEquals(UP_AREA_KM2.get(b), a, 0.02 * UP_AREA_KM2.get(b), "площа басейну " + b.title());
        }
        for (Map.Entry<String, Double> g : GROUP_AREA_KM2.entrySet()) {
            if (masks.containsKey(g.getKey())) {
                double a = masks.get(g.getKey()).area() / KM2;
                assertEquals(g.getValue(), a, GROUP_AREA_TOLERANCE * g.getValue(), "площа групи областей " + g.getKey());
            }
        }
    }

    private static Double reference(String key) {
        if (key.equals(StudyRegions.UKRAINE)) {
            return UKRAINE_AREA_KM2;
        }
        if (GROUP_AREA_KM2.containsKey(key)) {
            return GROUP_AREA_KM2.get(key);
        }
        for (Basin b : Basin.values()) {
            if (key.equals(b.code())) {
                return UP_AREA_KM2.get(b);
            }
        }
        return null;
    }

    // ---- Моделі суші ----

    static final Path GLDAS = Path.of("data/raw/gldas");
    static final Path ERA5 = Path.of("data/raw/era5land");
    static final Path DDK_DIR = Path.of("data/raw/ddk");
    /** Складники у файлах model_<модель>.txt (формат етапу 1; SM_TOP — у SoilMoistureIT). */
    private static final List<ModelStorage.Component> FILE_COMPONENTS = List.of(ModelStorage.Component.SM,
            ModelStorage.Component.SWE, ModelStorage.Component.CWS, ModelStorage.Component.TWS);
    static final int NMAX = 60;
    /** Область читання моделей: та сама, що й сітка масок. */
    static final NetcdfGridReader.Region REGION = new NetcdfGridReader.Region(43, 58, 16, 42);
    /** Крок підточок маски, градуси: кількість підточок у клітинці моделі — крок сітки / 0,05°. */
    private static final double MASK_SUBSTEP_DEG = 0.05;

    static Path modelDir(LandModel m) {
        return m == LandModel.ERA5LAND ? ERA5 : GLDAS.resolve(m.name());
    }

    /** Маски на сітці моделі з підточками ≈ 0,05°. */
    static Map<String, RegionMask> masksOn(GeographicGrid g) {
        double step = g.latNorthBound(0) - g.latSouthBound(0);
        int sub = Math.max(2, (int) Math.round(step / MASK_SUBSTEP_DEG));
        try {
            return StudyRegions.masks(g, NATURAL_EARTH, HYDROBASINS, admin1(), sub);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static Map<String, CorrectedSeries.Series> centres;

    /** Ряди CSR, JPL, GFZ з усіма поправками (corr), один раз на запуск. */
    static synchronized Map<String, CorrectedSeries.Series> centres() throws IOException {
        if (centres == null) {
            centres = RawCorrectedSeries.build(RawCorrectedSeries.gia());
        }
        return centres;
    }

    static CorrectedSeries.Series csr() throws IOException {
        return centres().get("CSR");
    }

    /** Середня TWSA GRACE (n ≤ 60) по масках сітки 0,5°: місяці і ряди регіонів. */
    record Grace(List<YearMonth> months, double[] years, Map<String, double[]> series) {
    }

    static Grace grace(FilterChain chain, Map<String, RegionMask> masks) throws IOException {
        return grace(csr(), chain, masks);
    }

    static Grace grace(CorrectedSeries.Series s, FilterChain chain, Map<String, RegionMask> masks) throws IOException {
        return grace(s, chain, masks, LoveNumbers.Set.LOADDEF2019);
    }

    /** Те саме з іншим набором чисел Лява (для бюджету похибок). */
    static Grace grace(CorrectedSeries.Series s, FilterChain chain, Map<String, RegionMask> masks,
            LoveNumbers.Set love) throws IOException {
        double[] ewh = RawCorrectedSeries.ewhWeights(love, s.radius(), NMAX);
        double[] beta = chain.degreeWeights(s.radius(), NMAX);
        double[] w = new double[NMAX + 1];
        for (int n = 0; n <= NMAX; n++) {
            w[n] = ewh[n] * beta[n];
        }
        List<YearMonth> months = new ArrayList<>();
        double[] years = new double[s.months().size()];
        Map<String, double[]> out = new LinkedHashMap<>();
        masks.keySet().forEach(k -> out.put(k, new double[years.length]));
        int k = 0;
        for (CorrectedSeries.Month m : s.months()) {
            double[][] v = ShSynthesis.grid(chain.apply(m.anomalies()), w, GRID);
            months.add(m.month());
            years[k] = m.midYear();
            for (Map.Entry<String, RegionMask> e : masks.entrySet()) {
                out.get(e.getKey())[k] = e.getValue().mean(v);
            }
            k++;
        }
        return new Grace(months, years, out);
    }

    /** Залишки після МНК-моделі «зсув + тренд». */
    static double[] detrend(double[] t, double[] y) {
        double[][] x = new double[t.length][1];
        for (int k = 0; k < t.length; k++) {
            x[k][0] = t[k] - 2015;
        }
        OLSMultipleLinearRegression ols = new OLSMultipleLinearRegression();
        ols.newSampleData(y, x);
        return ols.estimateResiduals();
    }

    @Test
    void landModelSeriesAgreeWithGrace() throws IOException {
        assumeTrue(Files.exists(NATURAL_EARTH) && Files.exists(HYDROBASINS) && Files.isDirectory(DDK_DIR),
                "немає меж або DDK");
        Map<String, RegionMask> masks05 = masksOn(GRID);
        Grace g = grace(FilterChain.ddk(DdkFilter.Level.DDK3, DDK_DIR), masks05);
        Files.createDirectories(OUT);
        for (LandModel model : LandModel.values()) {
            Path dir = modelDir(model);
            if (!Files.isDirectory(dir) || model.files(dir).isEmpty()) {
                System.out.println(model + ": немає файлів");
                continue;
            }
            long t0 = System.nanoTime();
            Map<String, RegionMask>[] used = new Map[1];
            ModelStorage s = ModelStorage.read(model, dir, REGION, grid -> used[0] = masksOn(grid))
                    .anomalies(RawCorrectedSeries.REF);
            double sec = (System.nanoTime() - t0) * 1e-9;
            try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve("model_" + model + ".txt"),
                    StandardCharsets.UTF_8))) {
                w.printf(Locale.ROOT, "# %s: аномалії (опорний період %.1f-%.3f) середніх по масках, мм%n", model,
                        RawCorrectedSeries.REF.startYear(), RawCorrectedSeries.REF.endYear());
                w.print("# decimal_year");
                for (String r : s.regions()) {
                    for (ModelStorage.Component c : FILE_COMPONENTS) {
                        w.print(" " + r + "_" + c);
                    }
                }
                w.println();
                double[] t = s.decimalYears();
                for (int k = 0; k < t.length; k++) {
                    w.printf(Locale.ROOT, "%.4f", t[k]);
                    for (String r : s.regions()) {
                        for (ModelStorage.Component c : FILE_COMPONENTS) {
                            w.printf(Locale.ROOT, " %.3f", s.series(r, c)[k]);
                        }
                    }
                    w.println();
                }
            }
            // Покриття басейнів сіткою моделі: площа маски на сітці моделі / на сітці 0,5°.
            StringBuilder cov = new StringBuilder();
            for (Basin b : Basin.values()) {
                cov.append(String.format(Locale.ROOT, " %s %.3f", b.code(),
                        used[0].get(b.code()).area() / masks05.get(b.code()).area()));
            }
            // Узгодженість з GRACE над Україною: кореляція рядів без тренду на спільних місяцях.
            double[] mt = s.aligned(StudyRegions.UKRAINE, ModelStorage.Component.TWS, g.months());
            List<double[]> pairs = new ArrayList<>();
            for (int k = 0; k < mt.length; k++) {
                if (!Double.isNaN(mt[k])) {
                    pairs.add(new double[] {g.years()[k], mt[k], g.series().get(StudyRegions.UKRAINE)[k]});
                }
            }
            double[] tt = pairs.stream().mapToDouble(p -> p[0]).toArray();
            double[] r1 = detrend(tt, pairs.stream().mapToDouble(p -> p[1]).toArray());
            double[] r2 = detrend(tt, pairs.stream().mapToDouble(p -> p[2]).toArray());
            double r = new PearsonsCorrelation().correlation(r1, r2);
            System.out.printf(Locale.ROOT, "%s: місяців %d (%s…%s), спільних з GRACE %d, r без тренду %.3f, %.1f с;"
                    + " покриття%s%n", model, s.months().size(), s.months().get(0),
                    s.months().get(s.months().size() - 1), pairs.size(), r, sec, cov);
            if (model.isGlobal()) {
                assertTrue(r > 0.7, model + ": r = " + r);
            }
        }
    }

    // ---- Коефіцієнти підсилення ----

    /** Глобальна область читання GLDAS (для аналізу за сферичними функціями). */
    static final NetcdfGridReader.Region GLOBE = new NetcdfGridReader.Region(-90, 90, -180, 180);

    /**
     * k за моделлю GLDAS для тих самих регіонів і того самого фільтра, що й дані GRACE. Модельна TWS
     * читається глобально місяць за місяцем.
     */
    static GainFactors.Result gain(LandModel model, FilterChain chain) throws IOException {
        return gain(model, chain, HydroIT::masksOn);
    }

    /** k для регіонів, які задає функція масок (сітка → маски з тими самими ключами на будь-якій сітці). */
    static GainFactors.Result gain(LandModel model, FilterChain chain,
            java.util.function.Function<GeographicGrid, Map<String, RegionMask>> regions) throws IOException {
        CorrectedSeries.Series s = csr();
        double[] ewh = RawCorrectedSeries.ewhWeights(LoveNumbers.Set.LOADDEF2019, s.radius(), NMAX);
        GainFactors gf = null;
        for (Path f : model.files(modelDir(model))) {
            for (LandModel.Month m : model.read(f, GLOBE)) {
                if (gf == null) {
                    gf = new GainFactors(m.grid(), GRID, regions.apply(m.grid()), regions.apply(GRID), chain, ewh,
                            s.radius(), NMAX);
                }
                gf.add(ModelStorage.midMonth(m.month()), m.components().tws());
            }
        }
        return gf.result(RawCorrectedSeries.REF);
    }

    @Test
    void gainFactorsFromGldas() throws IOException {
        assumeTrue(Files.exists(NATURAL_EARTH) && Files.exists(HYDROBASINS) && Files.isDirectory(DDK_DIR)
                && Files.isDirectory(GLDAS), "немає меж, DDK або GLDAS");
        FilterChain chain = FilterChain.ddk(DdkFilter.Level.DDK3, DDK_DIR);
        Map<LandModel, GainFactors.Result> res = new LinkedHashMap<>();
        for (LandModel m : LandModel.values()) {
            if (m.isGlobal()) {
                long t0 = System.nanoTime();
                res.put(m, gain(m, chain));
                System.out.printf(Locale.ROOT, "%s: %.1f с%n", m, (System.nanoTime() - t0) * 1e-9);
            }
        }
        // Середнє за моделями k для кожного регіону і клітинки.
        List<String> regions = new ArrayList<>(res.values().iterator().next().regionGain().keySet());
        double[][] cellMean = new double[GRID.nlat()][GRID.nlon()];
        for (GainFactors.Result r : res.values()) {
            for (int i = 0; i < GRID.nlat(); i++) {
                for (int j = 0; j < GRID.nlon(); j++) {
                    cellMean[i][j] += r.cellGain()[i][j] / res.size();
                }
            }
        }
        Files.createDirectories(OUT);
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve("gain_" + chain.name() + ".txt"),
                StandardCharsets.UTF_8))) {
            w.printf(Locale.ROOT, "# Коефіцієнти підсилення k = Σxy/Σx² за TWS GLDAS-2.1, фільтр %s, n ≤ %d, "
                    + "аномалії відносно %.1f-%.3f%n", chain.name(), NMAX, RawCorrectedSeries.REF.startYear(),
                    RawCorrectedSeries.REF.endYear());
            w.print("# регіон");
            res.keySet().forEach(m -> w.print(" " + m));
            w.println(" середнє розкид");
            for (String reg : regions) {
                double[] k = res.values().stream().mapToDouble(r -> r.regionGain().get(reg)).toArray();
                double mean = java.util.Arrays.stream(k).average().orElseThrow();
                double spread = java.util.Arrays.stream(k).max().orElseThrow() - java.util.Arrays.stream(k).min().orElseThrow();
                w.printf(Locale.ROOT, "%-24s", reg);
                for (double v : k) {
                    w.printf(Locale.ROOT, " %6.3f", v);
                }
                w.printf(Locale.ROOT, " %6.3f %6.3f%n", mean, spread);
                System.out.printf(Locale.ROOT, "k %-24s %s середнє %.3f%n", reg, java.util.Arrays.toString(k), mean);
            }
        }
        for (Map.Entry<LandModel, GainFactors.Result> e : res.entrySet()) {
            NetcdfGridWriter.write(OUT.resolve("gain_" + chain.name() + "_" + e.getKey() + ".nc"),
                    GridSeries.ofField("gain", "1", "коефіцієнт підсилення k за " + e.getKey(), GRID,
                            e.getValue().cellGain()), "Коефіцієнт підсилення " + chain.name(), "GLDAS-2.1 " + e.getKey());
        }
        // Ряди y (без згладжування) і x (шляхом GRACE) регіонів: для оцінки залишкового витоку (BudgetIT).
        for (Map.Entry<LandModel, GainFactors.Result> e : res.entrySet()) {
            GainFactors.Result r = e.getValue();
            try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(
                    OUT.resolve("gain_series_" + chain.name() + "_" + e.getKey() + ".txt"), StandardCharsets.UTF_8))) {
                w.printf(Locale.ROOT, "# TWS %s, мм: y — без згладжування, x — шляхом GRACE (%s, n ≤ %d); аномалії "
                        + "відносно %.1f-%.3f%n# decimal_year", e.getKey(), chain.name(), NMAX,
                        RawCorrectedSeries.REF.startYear(), RawCorrectedSeries.REF.endYear());
                regions.forEach(reg -> w.print(" y_" + reg + " x_" + reg));
                w.println();
                for (int k = 0; k < r.decimalYears().length; k++) {
                    w.printf(Locale.ROOT, "%.4f", r.decimalYears()[k]);
                    for (String reg : regions) {
                        w.printf(Locale.ROOT, " %.3f %.3f", r.truth().get(reg)[k], r.filtered().get(reg)[k]);
                    }
                    w.println();
                }
            }
        }
        NetcdfGridWriter.write(OUT.resolve("gain_" + chain.name() + "_GLDAS.nc"),
                GridSeries.ofField("gain", "1", "середній за Noah, CLSM, VIC коефіцієнт підсилення k", GRID, cellMean),
                "Коефіцієнт підсилення " + chain.name(), "GLDAS-2.1 Noah, CLSM, VIC");
        for (GainFactors.Result r : res.values()) {
            double k = r.regionGain().get(StudyRegions.UKRAINE);
            assertTrue(k > 1.0 && k < 2.0, "k України = " + k);
        }
    }

    // ---- GWSA ----

    /** Тренд (мм/рік), річна амплітуда (мм) за МНК: зсув, тренд, річна і піврічна гармоніки (план, розд. 4). */
    static double[] trendAnnual(double[] t, double[] y) {
        List<double[]> rows = new ArrayList<>();
        for (int k = 0; k < t.length; k++) {
            if (!Double.isNaN(y[k])) {
                rows.add(new double[] {t[k], y[k]});
            }
        }
        double[][] x = new double[rows.size()][5];
        double[] yy = new double[rows.size()];
        for (int k = 0; k < rows.size(); k++) {
            double tk = rows.get(k)[0];
            x[k] = new double[] {tk - 2015, Math.cos(2 * Math.PI * tk), Math.sin(2 * Math.PI * tk),
                Math.cos(4 * Math.PI * tk), Math.sin(4 * Math.PI * tk)};
            yy[k] = rows.get(k)[1];
        }
        OLSMultipleLinearRegression ols = new OLSMultipleLinearRegression();
        ols.newSampleData(yy, x);
        double[] b = ols.estimateRegressionParameters();
        return new double[] {b[1], Math.hypot(b[2], b[3])};
    }

    /** Середні по регіонах k за трьома моделями GLDAS для фільтра. */
    static Map<String, Double> meanGain(FilterChain chain) throws IOException {
        return meanGain(chain, HydroIT::masksOn);
    }

    /** Середні по регіонах k за трьома моделями GLDAS для фільтра і заданих масок. */
    static Map<String, Double> meanGain(FilterChain chain,
            java.util.function.Function<GeographicGrid, Map<String, RegionMask>> regions) throws IOException {
        Map<String, Double> sum = new LinkedHashMap<>();
        int n = 0;
        for (LandModel m : LandModel.values()) {
            if (m.isGlobal()) {
                gain(m, chain, regions).regionGain().forEach((r, k) -> sum.merge(r, k, Double::sum));
                n++;
            }
        }
        int cnt = n;
        sum.replaceAll((r, k) -> k / cnt);
        return sum;
    }

    /** Члени ансамблю GWSA (центр_модель → ряд) на спільній осі місяців для одного регіону. */
    static Map<String, double[]> members(String region, List<YearMonth> axis, Map<String, Grace> grace,
            Map<LandModel, ModelStorage> models, Map<String, Double> gain) {
        Map<String, double[]> out = new LinkedHashMap<>();
        for (Map.Entry<String, Grace> g : grace.entrySet()) {
            Map<YearMonth, Integer> idx = new java.util.HashMap<>();
            for (int k = 0; k < g.getValue().months().size(); k++) {
                idx.put(g.getValue().months().get(k), k);
            }
            double[] tw = new double[axis.size()];
            for (int k = 0; k < tw.length; k++) {
                Integer i = idx.get(axis.get(k));
                tw[k] = i == null ? Double.NaN : g.getValue().series().get(region)[i];
            }
            for (Map.Entry<LandModel, ModelStorage> m : models.entrySet()) {
                ModelStorage s = m.getValue();
                out.put(g.getKey() + "_" + m.getKey(), Gwsa.compute(tw, gain.get(region),
                        s.aligned(region, ModelStorage.Component.SM, axis),
                        s.aligned(region, ModelStorage.Component.SWE, axis),
                        s.aligned(region, ModelStorage.Component.CWS, axis)));
            }
        }
        return out;
    }

    @Test
    void groundwaterEnsemble() throws IOException {
        assumeTrue(Files.exists(NATURAL_EARTH) && Files.exists(HYDROBASINS) && Files.isDirectory(DDK_DIR)
                && Files.isDirectory(GLDAS), "немає меж, DDK або GLDAS");
        Map<String, RegionMask> masks05 = masksOn(GRID);
        Map<LandModel, ModelStorage> models = new LinkedHashMap<>();
        for (LandModel m : LandModel.values()) {
            Path dir = modelDir(m);
            if (Files.isDirectory(dir) && !m.files(dir).isEmpty()) {
                models.put(m, ModelStorage.read(m, dir, REGION, HydroIT::masksOn).anomalies(RawCorrectedSeries.REF));
            }
        }
        List<FilterChain> chains = List.of(FilterChain.ddk(DdkFilter.Level.DDK3, DDK_DIR),
                FilterChain.ddk(DdkFilter.Level.DDK2, DDK_DIR), FilterChain.gauss(300e3));
        Files.createDirectories(OUT);
        try (PrintWriter sum = new PrintWriter(Files.newBufferedWriter(OUT.resolve("gwsa_summary.txt"),
                StandardCharsets.UTF_8))) {
            sum.printf(Locale.ROOT, "# GWSA = k·TWSA − SM − SWE − CWS; ансамбль %d центри × %d моделі %s; "
                    + "тренд і річна амплітуда — МНК (зсув, тренд, 1 і 2 цикли/рік)%n", centres().size(), models.size(),
                    models.keySet());
            sum.println("# фільтр регіон k місяців тренд_TWSA тренд_SM+SWE+CWS тренд_GWSA тренд_мін тренд_макс "
                    + "ампл_GWSA розкид_сер_мм");
            for (FilterChain chain : chains) {
                Map<String, Double> gain = meanGain(chain);
                Map<String, Grace> grace = new LinkedHashMap<>();
                java.util.TreeSet<YearMonth> all = new java.util.TreeSet<>();
                for (Map.Entry<String, CorrectedSeries.Series> c : centres().entrySet()) {
                    Grace g = grace(c.getValue(), chain, masks05);
                    grace.put(c.getKey(), g);
                    all.addAll(g.months());
                }
                List<YearMonth> axis = new ArrayList<>(all);
                double[] t = axis.stream().mapToDouble(ModelStorage::midMonth).toArray();
                for (String region : masks05.keySet()) {
                    Map<String, double[]> mem = members(region, axis, grace, models, gain);
                    Gwsa.Ensemble e = Gwsa.ensemble(new ArrayList<>(mem.values()));
                    double[] tr = trendAnnual(t, e.mean());
                    double tmin = Double.POSITIVE_INFINITY;
                    double tmax = Double.NEGATIVE_INFINITY;
                    for (double[] m : mem.values()) {
                        double v = trendAnnual(t, m)[0];
                        tmin = Math.min(tmin, v);
                        tmax = Math.max(tmax, v);
                    }
                    // Тренди складників: k·TWSA (середнє центрів) і SM+SWE+CWS (середнє моделей).
                    List<double[]> tw = new ArrayList<>();
                    for (Grace g : grace.values()) {
                        double[] x = new double[axis.size()];
                        Map<YearMonth, Integer> idx = new java.util.HashMap<>();
                        for (int k = 0; k < g.months().size(); k++) {
                            idx.put(g.months().get(k), k);
                        }
                        for (int k = 0; k < x.length; k++) {
                            Integer i = idx.get(axis.get(k));
                            x[k] = i == null ? Double.NaN : gain.get(region) * g.series().get(region)[i];
                        }
                        tw.add(x);
                    }
                    List<double[]> st = new ArrayList<>();
                    for (ModelStorage s : models.values()) {
                        double[] a = s.aligned(region, ModelStorage.Component.SM, axis);
                        double[] b = s.aligned(region, ModelStorage.Component.SWE, axis);
                        double[] c = s.aligned(region, ModelStorage.Component.CWS, axis);
                        double[] x = new double[a.length];
                        for (int k = 0; k < x.length; k++) {
                            x[k] = a[k] + b[k] + c[k];
                        }
                        st.add(x);
                    }
                    double[] twMean = Gwsa.ensemble(tw).mean();
                    double[] stMean = Gwsa.ensemble(st).mean();
                    double trT = trendAnnual(t, twMean)[0];
                    double trS = trendAnnual(t, stMean)[0];
                    double meanSpread = java.util.Arrays.stream(e.spread()).filter(v -> !Double.isNaN(v)).average()
                            .orElse(Double.NaN);
                    int nm = (int) java.util.Arrays.stream(e.mean()).filter(v -> !Double.isNaN(v)).count();
                    sum.printf(Locale.ROOT, "%-6s %-22s %5.3f %4d %7.2f %7.2f %7.2f %7.2f %7.2f %6.1f %6.1f%n",
                            chain.name(), region, gain.get(region), nm, trT, trS, tr[0], tmin, tmax, tr[1], meanSpread);
                    if (!chain.name().equals("DDK3")) {
                        // Ряди інших фільтрів — для складника «фільтр» бюджету похибок (BudgetIT).
                        Files.createDirectories(OUT.resolve("filters"));
                        writeSeries(OUT.resolve("filters").resolve("gwsa_" + chain.name() + "_" + region + ".txt"),
                                chain.name(), region, t, twMean, stMean, mem, e);
                    }
                    if (chain.name().equals("DDK3")) {
                        writeSeries(OUT.resolve("gwsa_" + region + ".txt"), chain.name(), region, t, twMean, stMean, mem, e);
                        if (region.equals(StudyRegions.UKRAINE)) {
                            System.out.printf(Locale.ROOT, "GWSA України: місяців %d, тренд %.2f мм/рік (члени %.2f…%.2f),"
                                    + " TWSA·k %.2f, SM+SWE+CWS %.2f, річна амплітуда %.1f мм, розкид %.1f мм%n", nm,
                                    tr[0], tmin, tmax, trT, trS, tr[1], meanSpread);
                            assertTrue(nm > 250, "місяців GWSA " + nm);
                            assertTrue(tr[1] > 5 && tr[1] < 150, "річна амплітуда " + tr[1]);
                            assertTrue(Math.abs(tr[0]) < 30, "тренд " + tr[0]);
                        }
                    }
                }
            }
        }
    }

    private static void writeSeries(Path file, String filter, String region, double[] t, double[] twsa, double[] storage,
            Map<String, double[]> mem, Gwsa.Ensemble e) throws IOException {
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(file, StandardCharsets.UTF_8))) {
            w.printf(Locale.ROOT, "# GWSA регіону %s, мм (%s, k — середнє GLDAS); аномалії відносно %.1f-%.3f%n",
                    region, filter, RawCorrectedSeries.REF.startYear(), RawCorrectedSeries.REF.endYear());
            w.println("# kTWSA — k·TWSA, середнє центрів; SM+SWE+CWS — середнє моделей; далі члени центр_модель");
            w.print("# decimal_year mean spread min max count kTWSA SM+SWE+CWS");
            mem.keySet().forEach(k -> w.print(" " + k));
            w.println();
            for (int k = 0; k < t.length; k++) {
                w.printf(Locale.ROOT, "%.4f %.2f %.2f %.2f %.2f %d %.2f %.2f", t[k], e.mean()[k], e.spread()[k],
                        e.min()[k], e.max()[k], e.count()[k], twsa[k], storage[k]);
                for (double[] m : mem.values()) {
                    w.printf(Locale.ROOT, " %.2f", m[k]);
                }
                w.println();
            }
        }
    }
}
