package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static ua.geodesy.gracegw.hydro.HydroIT.DDK_DIR;
import static ua.geodesy.gracegw.hydro.HydroIT.GLDAS;
import static ua.geodesy.gracegw.hydro.HydroIT.GRID;
import static ua.geodesy.gracegw.hydro.HydroIT.HYDROBASINS;
import static ua.geodesy.gracegw.hydro.HydroIT.NATURAL_EARTH;
import static ua.geodesy.gracegw.hydro.HydroIT.NMAX;
import static ua.geodesy.gracegw.hydro.HydroIT.OUT;
import static ua.geodesy.gracegw.hydro.HydroIT.REGION;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.CorrectedSeries;
import ua.geodesy.gracegw.corr.LoveNumbers;
import ua.geodesy.gracegw.corr.RawCorrectedSeries;
import ua.geodesy.gracegw.filter.DdkFilter;
import ua.geodesy.gracegw.filter.FilterChain;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ua.geodesy.gracegw.stats.Correlation;
import ua.geodesy.gracegw.stats.Seasonal;

/**
 * Супутникова волога кореневої зони ESA CCI SM (0–1 м) проти SM 0–1 м моделей суші (Noah, CLSM, ERA5-Land) і
 * варіант GWSA, де модельну SM 0–1 м замінено на CCI: чи недооцінюють моделі дефіцит вологи в посуху
 * 2015–2019 рр. (звіт 07, розд. 6.2). Запуск: {@code ./mvnw test -Dtest=SoilMoistureIT} після WellsIT (потрібні
 * wells_<регіон>.txt); без даних тест пропускається. Результати — у {@code data/processed/hydro/}:
 * {@code sm_cci_summary.txt}, {@code sm_cci_<регіон>.txt}, {@code wells_cci_summary.txt},
 * {@code wells_cci_<регіон>.txt}.
 */
class SoilMoistureIT {

    static final Path CCI = Path.of("data/raw/cci_sm");

    /** Моделі з товщею 0–1 м (VIC межі 1 м не має). */
    private static final List<LandModel> MODELS = List.of(LandModel.NOAH, LandModel.CLSM, LandModel.ERA5LAND);

    /** Періоди для оцінки дефіциту: до посух, посухи 2015–2019 рр., після них (десяткові роки). */
    private static final double BEFORE_START = 2004.0;
    private static final double DROUGHT_START = 2015.0;
    private static final double AFTER_START = 2020.0;
    private static final double SERIES_END = 2027.0;

    /** Перевірки правдоподібності: шар води CCI 0–1 м, мм; кореляція з моделями; літнє покриття. */
    private static final double MIN_RZSM_MM = 100;
    private static final double MAX_RZSM_MM = 500;
    private static final double MIN_R_WITH_MODELS = 0.3;
    private static final double MIN_SUMMER_COVERAGE = 0.9;
    private static final int SUMMER_FIRST = 5;
    private static final int SUMMER_LAST = 9;

    /** Маски етапу 1 і три регіони свердловин (WellsIT). */
    static Map<String, RegionMask> regions(GeographicGrid g) {
        Map<String, RegionMask> out = new LinkedHashMap<>(HydroIT.masksOn(g));
        out.putAll(WellsIT.regions(g));
        return out;
    }

    /** Середнє ряду за місяці [from, to) з наявними значеннями в обох рядах (маска {@code both}). */
    private static double mean(double[] t, double[] y, double[] both, double from, double to) {
        double s = 0;
        int n = 0;
        for (int k = 0; k < t.length; k++) {
            if (t[k] >= from && t[k] < to && !Double.isNaN(y[k]) && !Double.isNaN(both[k])) {
                s += y[k];
                n++;
            }
        }
        return n > 0 ? s / n : Double.NaN;
    }

    /** Зсув середнього за [from, to) відносно 2004–2014 рр. на спільних місяцях двох рядів. */
    private static double shift(double[] t, double[] y, double[] both, double from, double to) {
        return mean(t, y, both, from, to) - mean(t, y, both, BEFORE_START, DROUGHT_START);
    }

    /** Ряд на осі місяців (NaN, якщо місяця немає). */
    private static double[] onAxis(List<YearMonth> months, double[] x, List<YearMonth> axis) {
        Map<YearMonth, Integer> idx = new HashMap<>();
        for (int k = 0; k < months.size(); k++) {
            idx.put(months.get(k), k);
        }
        double[] out = new double[axis.size()];
        for (int k = 0; k < out.length; k++) {
            Integer i = idx.get(axis.get(k));
            out[k] = i == null ? Double.NaN : x[i];
        }
        return out;
    }

    /** Середня z-оцінка свердловин регіону з wells_<регіон>.txt (WellsIT) на осі місяців. */
    private static double[] wellsZ(String region, List<YearMonth> axis) throws IOException {
        Map<YearMonth, Double> z = new HashMap<>();
        for (String line : Files.readAllLines(OUT.resolve("wells_" + region + ".txt"), StandardCharsets.UTF_8)) {
            if (line.startsWith("#") || line.isBlank()) {
                continue;
            }
            String[] p = line.trim().split("\\s+");
            double t = Double.parseDouble(p[0]);
            int year = (int) Math.floor(t);
            int month = (int) Math.floor((t - year) * HydroConstants.MONTHS_PER_YEAR) + 1;
            z.put(YearMonth.of(year, month), Double.parseDouble(p[3]));
        }
        double[] out = new double[axis.size()];
        for (int k = 0; k < out.length; k++) {
            out[k] = z.getOrDefault(axis.get(k), Double.NaN);
        }
        return out;
    }

    @Test
    void satelliteSoilMoistureAgainstModelsAndWells() throws IOException {
        assumeTrue(Files.isDirectory(CCI) && Files.exists(NATURAL_EARTH) && Files.exists(HYDROBASINS)
                && Files.isDirectory(DDK_DIR) && Files.isDirectory(GLDAS) && Files.exists(SurfaceWaterIT.HYDROLAKES)
                && Files.exists(OUT.resolve("wells_east_poland.txt")),
                "немає CCI SM, меж, DDK, GLDAS, HydroLAKES або результатів WellsIT");
        Files.createDirectories(OUT);

        // ---- CCI SM 0–1 м і моделі ----
        SatelliteSoilMoisture.Series cci = SatelliteSoilMoisture.read(CCI, SatelliteSoilMoisture.ROOT_ZONE, REGION,
                SoilMoistureIT::regions);
        List<YearMonth> cm = cci.months();
        double[] tc = cm.stream().mapToDouble(ModelStorage::midMonth).toArray();
        Map<LandModel, ModelStorage> models = new EnumMap<>(LandModel.class);
        for (LandModel m : MODELS) {
            models.put(m, ModelStorage.read(m, HydroIT.modelDir(m), REGION, SoilMoistureIT::regions)
                    .anomalies(RawCorrectedSeries.REF));
        }
        System.out.printf(Locale.ROOT, "CCI SM: %d місяців, %s…%s%n", cm.size(), cm.get(0), cm.get(cm.size() - 1));

        Map<String, double[]> cciAnom = new LinkedHashMap<>();
        try (PrintWriter sum = new PrintWriter(Files.newBufferedWriter(OUT.resolve("sm_cci_summary.txt"),
                StandardCharsets.UTF_8))) {
            sum.printf(Locale.ROOT, "# Волога 0–1 м: ESA CCI SM (C3S RZSM, Pasik et al., 2023) проти моделей суші, аномалії"
                    + " відносно %.1f-%.3f, мм; r_ds — кореляція без сезонного ходу, r_dt — ще й без тренду (n_eff за"
                    + " Bartlett, 1935; Afyouni et al., 2019); тренди мм/рік; річна амплітуда мм; зсув — середнє 2015–2019 і"
                    + " 2020–2026 мінус 2004–2014 на спільних місяцях, мм; покриття — частка місяців з даними CCI і"
                    + " середня частка площі з даними в травні–вересні; рівень — середній шар води CCI, мм%n",
                    RawCorrectedSeries.REF.startYear(), RawCorrectedSeries.REF.endYear());
            sum.println("# регіон модель n r_ds p_ds r_dt тренд_CCI тренд_M амп_CCI амп_M зсув1519_CCI зсув1519_M"
                    + " зсув2026_CCI зсув2026_M покриття_міс покриття_літо рівень_CCI");
            for (String reg : cci.millimetres().keySet()) {
                double[] raw = cci.millimetres().get(reg);
                double[] a = ModelStorage.minusReferenceMean(raw, tc, RawCorrectedSeries.REF);
                cciAnom.put(reg, a);
                double level = 0;
                int nl = 0;
                double summer = 0;
                int ns = 0;
                for (int k = 0; k < raw.length; k++) {
                    if (!Double.isNaN(raw[k])) {
                        level += raw[k];
                        nl++;
                    }
                    int mo = cm.get(k).getMonthValue();
                    if (mo >= SUMMER_FIRST && mo <= SUMMER_LAST) {
                        summer += cci.coverage().get(reg)[k];
                        ns++;
                    }
                }
                level /= nl;
                summer /= ns;
                double monthsShare = (double) nl / raw.length;
                double[] ta = HydroIT.trendAnnual(tc, a);
                Map<String, double[]> series = new LinkedHashMap<>();
                series.put("CCI", a);
                for (LandModel m : MODELS) {
                    double[] sm = models.get(m).aligned(reg, ModelStorage.Component.SM_TOP, cm);
                    series.put(m.name(), sm);
                    double[] aDs = Seasonal.removeClimatology(cm, a);
                    double[] mDs = Seasonal.removeClimatology(cm, sm);
                    Correlation.Result r = Correlation.pearson(cm, aDs, mDs);
                    Correlation.Result rDt = Correlation.pearson(cm, Seasonal.removeTrend(tc, aDs),
                            Seasonal.removeTrend(tc, mDs));
                    double[] tm = HydroIT.trendAnnual(tc, sm);
                    sum.printf(Locale.ROOT, "%-22s %-8s %3d %7.4f %8.2e %7.4f %7.2f %7.2f %6.1f %6.1f %7.1f %7.1f %7.1f"
                                    + " %7.1f %5.2f %5.2f %6.1f%n", reg, m, r.n(), r.r(), r.p(), rDt.r(), ta[0], tm[0],
                            ta[1], tm[1], shift(tc, a, sm, DROUGHT_START, AFTER_START),
                            shift(tc, sm, a, DROUGHT_START, AFTER_START), shift(tc, a, sm, AFTER_START, SERIES_END),
                            shift(tc, sm, a, AFTER_START, SERIES_END), monthsShare, summer, level);
                    if (reg.equals(StudyRegions.UKRAINE)) {
                        System.out.printf(Locale.ROOT, "Україна, CCI проти %s: r без сезону %.2f, без тренду %.2f;"
                                + " зсув 2015–2019: CCI %.1f, модель %.1f мм%n", m, r.r(), rDt.r(),
                                shift(tc, a, sm, DROUGHT_START, AFTER_START), shift(tc, sm, a, DROUGHT_START, AFTER_START));
                        assertTrue(r.r() > MIN_R_WITH_MODELS, "r CCI з " + m + " = " + r.r());
                    }
                }
                if (reg.equals(StudyRegions.UKRAINE)) {
                    System.out.printf(Locale.ROOT, "Україна: шар CCI %.0f мм, місяців з даними %.2f, літнє покриття %.2f%n",
                            level, monthsShare, summer);
                    assertTrue(level > MIN_RZSM_MM && level < MAX_RZSM_MM, "шар CCI " + level);
                    assertTrue(summer > MIN_SUMMER_COVERAGE, "літнє покриття " + summer);
                }
                try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve("sm_cci_" + reg + ".txt"),
                        StandardCharsets.UTF_8))) {
                    w.printf(Locale.ROOT, "# %s: аномалії вологи 0–1 м, мм: ESA CCI SM і моделі суші; покриття — частка"
                            + " площі з даними CCI%n# decimal_year", reg);
                    series.keySet().forEach(k -> w.print(" " + k));
                    w.println(" coverage");
                    for (int k = 0; k < tc.length; k++) {
                        w.printf(Locale.ROOT, "%.4f", tc[k]);
                        for (double[] x : series.values()) {
                            w.printf(Locale.ROOT, " %8.2f", x[k]);
                        }
                        w.printf(Locale.ROOT, " %5.3f%n", cci.coverage().get(reg)[k]);
                    }
                }
            }
        }

        // ---- GWSA з модельною SM і з CCI замість SM 0–1 м (DDK3) ----
        FilterChain ddk3 = FilterChain.ddk(DdkFilter.Level.DDK3, DDK_DIR);
        Map<String, RegionMask> masks05 = WellsIT.regions(GRID);
        CorrectedSeries.Series csr = HydroIT.csr();
        double[] ewh = RawCorrectedSeries.ewhWeights(LoveNumbers.Set.LOADDEF2019, csr.radius(), NMAX);
        Map<Reservoir, List<double[][]>> rings = SurfaceWaterIT.rings();
        Map<String, Map<Reservoir, Double>> resp = new LinkedHashMap<>();
        for (Reservoir r : Reservoir.values()) {
            double[][] layer = SurfaceWater.unitLayer(RegionMask.of(SurfaceWaterIT.FINE, 4,
                    List.of(Polygon.of(rings.get(r)))));
            double[][] f = SurfaceWater.throughGracePath(layer, SurfaceWaterIT.FINE, GRID, ddk3, ewh, csr.radius(), NMAX);
            for (String reg : WellsIT.REGIONS) {
                resp.computeIfAbsent(reg, k -> new EnumMap<>(Reservoir.class)).put(r, masks05.get(reg).mean(f));
            }
        }
        Map<String, HydroIT.Grace> grace = new LinkedHashMap<>();
        TreeSet<YearMonth> all = new TreeSet<>();
        for (Map.Entry<String, CorrectedSeries.Series> e : HydroIT.centres().entrySet()) {
            HydroIT.Grace g = HydroIT.grace(e.getValue(), ddk3, masks05);
            grace.put(e.getKey(), g);
            all.addAll(g.months());
        }
        List<YearMonth> axis = new ArrayList<>(all);
        double[] t = axis.stream().mapToDouble(ModelStorage::midMonth).toArray();
        Map<Reservoir, double[]> dv = SurfaceWaterIT.volumes(axis, Reservoir.KAKHOVKA_RESIDUAL_KM3);
        Map<String, Double> gain = HydroIT.meanGain(ddk3, WellsIT::regions);
        try (PrintWriter sum = new PrintWriter(Files.newBufferedWriter(OUT.resolve("wells_cci_summary.txt"),
                StandardCharsets.UTF_8))) {
            sum.println("# GWSA (DDK3, з відніманням SWS_f; 3 центри × Noah, CLSM, ERA5-Land) з модельною SM і з CCI SM"
                    + " замість SM 0–1 м (_cci) проти середнього z-оцінок свердловин (WellsIT); r, r_ds — без сезону,"
                    + " r_dt — без сезону і тренду; тренди мм/рік; зсув — середня z-оцінка 2015–2026 мінус 2004–2014"
                    + " на спільних місяцях; місяців — спільних з GWSA_cci; _noTop — контроль: GWSA без SM 0–1 м"
                    + " (віднімаються лише шари моделі глибше 1 м)");
            sum.println("# регіон k n r r_ds r_dt n_cci r_cci r_ds_cci r_dt_cci тренд тренд_cci зсув_z зсув_z_cci"
                    + " зсув_z_свердл r_noTop r_ds_noTop r_dt_noTop тренд_noTop");
            for (String reg : WellsIT.REGIONS) {
                double k = gain.get(reg);
                double[] swsF = SurfaceWater.regionSeries(dv, resp.get(reg));
                double[] cciOnAxis = onAxis(cm, cciAnom.get(reg), axis);
                List<double[]> base = new ArrayList<>();
                List<double[]> alt = new ArrayList<>();
                List<double[]> noTop = new ArrayList<>();
                for (HydroIT.Grace g : grace.values()) {
                    double[] tw = WellsIT.onAxis(g, reg, axis);
                    for (ModelStorage s : models.values()) {
                        double[] sm = s.aligned(reg, ModelStorage.Component.SM, axis);
                        double[] top = s.aligned(reg, ModelStorage.Component.SM_TOP, axis);
                        double[] swe = s.aligned(reg, ModelStorage.Component.SWE, axis);
                        double[] cws = s.aligned(reg, ModelStorage.Component.CWS, axis);
                        double[] smCci = new double[sm.length];
                        double[] smDeep = new double[sm.length];
                        for (int i = 0; i < sm.length; i++) {
                            smDeep[i] = sm[i] - top[i];                  // лише шари глибше 1 м
                            smCci[i] = smDeep[i] + cciOnAxis[i];         // глибші шари моделі + CCI 0–1 м
                        }
                        base.add(Gwsa.compute(tw, k, sm, swe, cws, swsF));
                        alt.add(Gwsa.compute(tw, k, smCci, swe, cws, swsF));
                        noTop.add(Gwsa.compute(tw, k, smDeep, swe, cws, swsF));
                    }
                }
                double[] gB = Gwsa.ensemble(base).mean();
                double[] gC = Gwsa.ensemble(alt).mean();
                double[] zB = Wells.zScore(gB);
                double[] zC = Wells.zScore(gC);
                double[] gN = Gwsa.ensemble(noTop).mean();
                double[] zN = Wells.zScore(gN);
                double[] zW = wellsZ(reg, axis);
                Correlation.Result[] rb = variants(axis, t, zB, zW);
                Correlation.Result[] rc = variants(axis, t, zC, zW);
                Correlation.Result[] rn = variants(axis, t, zN, zW);
                double end = SERIES_END;
                sum.printf(Locale.ROOT, "%-14s %5.3f %3d %7.4f %7.4f %7.4f %3d %7.4f %7.4f %7.4f %7.2f %7.2f %6.2f %6.2f"
                                + " %6.2f %7.4f %7.4f %7.4f %7.2f%n", reg, k, rb[0].n(), rb[0].r(), rb[1].r(), rb[2].r(),
                        rc[0].n(), rc[0].r(), rc[1].r(), rc[2].r(), HydroIT.trendAnnual(t, gB)[0],
                        HydroIT.trendAnnual(t, gC)[0], shift(t, zB, zW, DROUGHT_START, end),
                        shift(t, zC, zW, DROUGHT_START, end), shift(t, zW, zC, DROUGHT_START, end), rn[0].r(),
                        rn[1].r(), rn[2].r(), HydroIT.trendAnnual(t, gN)[0]);
                System.out.printf(Locale.ROOT, "%s: r з моделями %.2f/%.2f/%.2f, з CCI %.2f/%.2f/%.2f (з сезоном/без/без"
                        + " тренду), без SM 0–1 м %.2f/%.2f/%.2f; тренд GWSA %.2f → %.2f мм/рік%n", reg, rb[0].r(),
                        rb[1].r(), rb[2].r(), rc[0].r(), rc[1].r(), rc[2].r(), rn[0].r(), rn[1].r(), rn[2].r(),
                        HydroIT.trendAnnual(t, gB)[0], HydroIT.trendAnnual(t, gC)[0]);
                try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve("wells_cci_" + reg + ".txt"),
                        StandardCharsets.UTF_8))) {
                    w.printf(Locale.ROOT, "# %s, DDK3: GWSA з модельною SM і з CCI SM 0–1 м, мм; z-оцінки обох і"
                            + " середнього свердловин; _noTop — без SM 0–1 м%n"
                            + "# decimal_year GWSA GWSA_cci zGWSA zGWSA_cci zWells zGWSA_noTop%n", reg);
                    for (int i = 0; i < t.length; i++) {
                        w.printf(Locale.ROOT, "%.4f %8.2f %8.2f %7.3f %7.3f %7.3f %7.3f%n", t[i], gB[i], gC[i], zB[i],
                                zC[i], zW[i], zN[i]);
                    }
                }
            }
        }
    }

    /** Кореляція з сезоном, без сезонного ходу і без сезону й тренду. */
    private static Correlation.Result[] variants(List<YearMonth> axis, double[] t, double[] x, double[] y) {
        double[] xs = Seasonal.removeClimatology(axis, x);
        double[] ys = Seasonal.removeClimatology(axis, y);
        return new Correlation.Result[] {Correlation.pearson(axis, x, y), Correlation.pearson(axis, xs, ys),
            Correlation.pearson(axis, Seasonal.removeTrend(t, xs), Seasonal.removeTrend(t, ys))};
    }
}
