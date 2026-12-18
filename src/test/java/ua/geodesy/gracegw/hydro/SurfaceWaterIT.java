package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import ua.geodesy.gracegw.io.DahitiReader;
import ua.geodesy.gracegw.io.GridSeries;
import ua.geodesy.gracegw.io.NetcdfGridWriter;
import ua.geodesy.gracegw.io.ShapefileReader;
import ua.geodesy.gracegw.sh.GeographicGrid;

/**
 * Запаси водосховищ (SWS) на справжніх даних: ряди ΔV з рівнів DAHITI, відгуки регіонів на 1 км³
 * (прямий і шляхом GRACE), ряди SWS регіонів і ансамбль GWSA з відніманням SWS. Запуск:
 * {@code ./mvnw test -Dtest=SurfaceWaterIT}; без даних тест пропускається. Результати — у
 * {@code data/processed/hydro/}: {@code reservoirs.txt}, {@code reservoirs.gmt}, {@code sws_<фільтр>.txt}, {@code sws_response.txt},
 * {@code gwsa_sws_summary.txt}, {@code gwsa_sws_<регіон>.txt}, {@code sws_DDK3_2023-07.nc}.
 */
class SurfaceWaterIT {

    static final Path HYDROLAKES = Path.of(
            "data/raw/hydrolakes/HydroLAKES_polys_v10_shp/HydroLAKES_polys_v10_shp/HydroLAKES_polys_v10.shp");
    static final Path DAHITI = Path.of("data/raw/dahiti");

    /** Дрібна сітка для шару водосховищ і прямих середніх (0,05° ≈ 5 км; дзеркала — від 140 км²). */
    static final GeographicGrid FINE = GeographicGrid.regular(43, 58, 16, 42, 0.05);

    /** Підточок уздовж осі клітинки 0,05° для масок водосховищ (частка клітинки з точністю ~1/16). */
    private static final int RESERVOIR_SUBDIVISIONS = 4;

    /** Атрибут ідентифікатора HydroLAKES. */
    private static final String HYLAK_ID = "Hylak_id";

    /** Кільця полігонів дзеркал водосховищ HydroLAKES ({@code [0]} — довготи, {@code [1]} — широти). */
    static Map<Reservoir, List<double[][]>> rings() throws IOException {
        Map<Reservoir, List<double[][]>> out = new EnumMap<>(Reservoir.class);
        for (ShapefileReader.ShapeRecord r : ShapefileReader.read(HYDROLAKES, REGION.lonWest(), REGION.latSouth(),
                REGION.lonEast(), REGION.latNorth())) {
            long id = ((Number) r.attributes().get(HYLAK_ID)).longValue();
            for (Reservoir res : Reservoir.values()) {
                if (res.hylakId() == id) {
                    out.put(res, r.parts());
                }
            }
        }
        return out;
    }

    /** Кільця у форматі GMT з кількома сегментами (заголовок сегмента — код водосховища). */
    private static void writeRings(Path file, Map<Reservoir, List<double[][]>> rings) throws IOException {
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(file, StandardCharsets.UTF_8))) {
            w.println("# Полігони дзеркал водосховищ HydroLAKES v1.0 (Messager et al., 2016), довгота широта");
            rings.forEach((r, parts) -> {
                for (double[][] p : parts) {
                    w.println("> " + r);
                    for (int i = 0; i < p[0].length; i++) {
                        w.printf(Locale.ROOT, "%.5f %.5f%n", p[0][i], p[1][i]);
                    }
                }
            });
        }
    }

    /** Ряди ΔV водосховищ (км³) на осі місяців, аномалії відносно опорного періоду; без рядів — нулі. */
    static Map<Reservoir, double[]> volumes(List<YearMonth> axis, double residualKm3) throws IOException {
        double[] t = axis.stream().mapToDouble(ModelStorage::midMonth).toArray();
        Map<Reservoir, double[]> out = new EnumMap<>(Reservoir.class);
        for (Reservoir r : Reservoir.values()) {
            if (!r.hasLevels()) {
                out.put(r, new double[axis.size()]);
                continue;
            }
            DahitiReader.WaterLevels w = DahitiReader.readWaterLevel(
                    DAHITI.resolve(String.valueOf(r.dahitiId())).resolve("water_level_altimetry.json"));
            ReservoirStorage.Series s = ReservoirStorage.build(w.levels(), r.areaKm2(), axis,
                    HydroConstants.SWS_CLIMATOLOGY_END, r.drainage(residualKm3));
            out.put(r, ModelStorage.minusReferenceMean(s.volume(), t, RawCorrectedSeries.REF));
        }
        return out;
    }

    private static double[] onAxis(HydroIT.Grace g, String region, List<YearMonth> axis) {
        Map<YearMonth, Integer> idx = new HashMap<>();
        for (int k = 0; k < g.months().size(); k++) {
            idx.put(g.months().get(k), k);
        }
        double[] x = new double[axis.size()];
        for (int k = 0; k < x.length; k++) {
            Integer i = idx.get(axis.get(k));
            x[k] = i == null ? Double.NaN : g.series().get(region)[i];
        }
        return x;
    }

    @Test
    void reservoirsAndGroundwater() throws IOException {
        assumeTrue(Files.exists(HYDROLAKES) && Files.isDirectory(DAHITI) && Files.exists(NATURAL_EARTH)
                && Files.exists(HYDROBASINS) && Files.isDirectory(DDK_DIR) && Files.isDirectory(GLDAS),
                "немає HydroLAKES, DAHITI, меж, DDK або GLDAS");
        Files.createDirectories(OUT);

        // ---- Відгуки регіонів на 1 км³ кожного водосховища ----
        Map<Reservoir, List<double[][]>> rings = rings();
        assertEquals(Reservoir.values().length, rings.size(), "знайдено полігонів HydroLAKES: " + rings.keySet());
        writeRings(OUT.resolve("reservoirs.gmt"), rings);
        Map<String, RegionMask> fineMasks = HydroIT.masksOn(FINE);
        Map<String, RegionMask> masks05 = HydroIT.masksOn(GRID);
        CorrectedSeries.Series csr = HydroIT.csr();
        double[] ewh = RawCorrectedSeries.ewhWeights(LoveNumbers.Set.LOADDEF2019, csr.radius(), NMAX);
        List<FilterChain> chains = List.of(FilterChain.ddk(DdkFilter.Level.DDK3, DDK_DIR),
                FilterChain.ddk(DdkFilter.Level.DDK2, DDK_DIR), FilterChain.gauss(300e3));
        Map<Reservoir, double[][]> layers = new EnumMap<>(Reservoir.class);
        // відгук[фільтр або DIRECT][регіон][водосховище], мм/км³
        Map<String, Map<String, Map<Reservoir, Double>>> resp = new LinkedHashMap<>();
        resp.put("DIRECT", new LinkedHashMap<>());
        chains.forEach(c -> resp.put(c.name(), new LinkedHashMap<>()));
        for (String reg : masks05.keySet()) {
            resp.values().forEach(m -> m.put(reg, new EnumMap<>(Reservoir.class)));
        }
        Map<String, Map<Reservoir, double[][]>> filteredLayers = new LinkedHashMap<>();
        for (Reservoir r : Reservoir.values()) {
            RegionMask m = RegionMask.of(FINE, RESERVOIR_SUBDIVISIONS, List.of(Polygon.of(rings.get(r))));
            double[][] layer = SurfaceWater.unitLayer(m);
            layers.put(r, layer);
            System.out.printf(Locale.ROOT, "%-14s площа полігона %6.0f км² (НПР %5.0f км²)%n", r.ukrainianName(),
                    m.area() / 1e6, r.areaKm2());
            for (String reg : masks05.keySet()) {
                resp.get("DIRECT").get(reg).put(r, fineMasks.get(reg).mean(layer));
            }
            for (FilterChain c : chains) {
                double[][] f = SurfaceWater.throughGracePath(layer, FINE, GRID, c, ewh, csr.radius(), NMAX);
                filteredLayers.computeIfAbsent(c.name(), k -> new EnumMap<>(Reservoir.class)).put(r, f);
                for (String reg : masks05.keySet()) {
                    resp.get(c.name()).get(reg).put(r, masks05.get(reg).mean(f));
                }
            }
        }
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve("sws_response.txt"),
                StandardCharsets.UTF_8))) {
            w.printf(Locale.ROOT, "# Відгук середнього по регіону на 1 км³ водосховища, мм/км³: DIRECT — без фільтра,"
                    + " інші — шляхом GRACE (n ≤ %d)%n# варіант регіон", NMAX);
            for (Reservoir r : Reservoir.values()) {
                w.print(" " + r);
            }
            w.println();
            resp.forEach((v, byReg) -> byReg.forEach((reg, byRes) -> {
                w.printf(Locale.ROOT, "%-6s %-22s", v, reg);
                for (Reservoir r : Reservoir.values()) {
                    w.printf(Locale.ROOT, " %7.4f", byRes.get(r));
                }
                w.println();
            }));
        }
        double ua = 1e9 / masks05.get(StudyRegions.UKRAINE).area() * 1e3;
        System.out.printf(Locale.ROOT, "Україна: 1 км³ = %.3f мм; Каховське прямо %.3f, DDK3 %.3f мм/км³%n", ua,
                resp.get("DIRECT").get(StudyRegions.UKRAINE).get(Reservoir.KAKHOVKA),
                resp.get("DDK3").get(StudyRegions.UKRAINE).get(Reservoir.KAKHOVKA));
        assertEquals(ua, resp.get("DIRECT").get(StudyRegions.UKRAINE).get(Reservoir.KAKHOVKA), 0.02 * ua);

        // ---- Ряди ΔV на осі місяців GRACE ----
        Map<String, Map<String, HydroIT.Grace>> graceByChain = new LinkedHashMap<>();
        TreeSet<YearMonth> all = new TreeSet<>();
        for (FilterChain c : chains) {
            Map<String, HydroIT.Grace> g = new LinkedHashMap<>();
            for (Map.Entry<String, CorrectedSeries.Series> e : HydroIT.centres().entrySet()) {
                HydroIT.Grace gr = HydroIT.grace(e.getValue(), c, masks05);
                g.put(e.getKey(), gr);
                all.addAll(gr.months());
            }
            graceByChain.put(c.name(), g);
        }
        List<YearMonth> axis = new ArrayList<>(all);
        double[] t = axis.stream().mapToDouble(ModelStorage::midMonth).toArray();
        Map<Reservoir, double[]> dv = volumes(axis, Reservoir.KAKHOVKA_RESIDUAL_KM3);
        int may23 = axis.indexOf(YearMonth.of(2023, 5));
        int jul23 = axis.indexOf(YearMonth.of(2023, 7));
        double loss = dv.get(Reservoir.KAKHOVKA)[may23] - dv.get(Reservoir.KAKHOVKA)[jul23];
        System.out.printf(Locale.ROOT, "Каховське: втрата травень→липень 2023 = %.2f км³ (Yi et al., 2025: 20,4 ± 1,4)%n",
                loss);
        assertTrue(loss > 15 && loss < 23, "втрата Каховського " + loss);
        double[] cascade = new double[axis.size()];
        dv.values().forEach(v -> {
            for (int k = 0; k < v.length; k++) {
                cascade[k] += v[k];
            }
        });
        double cascadeAmp = HydroIT.trendAnnual(java.util.Arrays.copyOf(t, may23),
                java.util.Arrays.copyOf(cascade, may23))[1];
        System.out.printf(Locale.ROOT, "Сума водосховищ до 05.2023: річна амплітуда %.2f км³%n", cascadeAmp);
        assertTrue(cascadeAmp > 0.3 && cascadeAmp < 10, "амплітуда " + cascadeAmp);
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve("reservoirs.txt"),
                StandardCharsets.UTF_8))) {
            w.printf(Locale.ROOT, "# ΔV водосховищ, км³, аномалії відносно %.1f-%.3f; DAHITI, A·Δh (Khilchevskyi et al.,"
                    + " 2022); Каховське — спорожнення від 6.06.2023%n# decimal_year",
                    RawCorrectedSeries.REF.startYear(), RawCorrectedSeries.REF.endYear());
            for (Reservoir r : Reservoir.values()) {
                w.print(" " + r);
            }
            w.println(" SUM");
            for (int k = 0; k < t.length; k++) {
                w.printf(Locale.ROOT, "%.4f", t[k]);
                for (Reservoir r : Reservoir.values()) {
                    w.printf(Locale.ROOT, " %.3f", dv.get(r)[k]);
                }
                w.printf(Locale.ROOT, " %.3f%n", cascade[k]);
            }
        }

        // ---- Поле SWS_f (DDK3) у липні 2023 р. для карти ----
        double[][] map = new double[GRID.nlat()][GRID.nlon()];
        for (Reservoir r : Reservoir.values()) {
            double[][] f = filteredLayers.get("DDK3").get(r);
            for (int i = 0; i < map.length; i++) {
                for (int j = 0; j < map[i].length; j++) {
                    map[i][j] += dv.get(r)[jul23] * f[i][j];
                }
            }
        }
        NetcdfGridWriter.write(OUT.resolve("sws_DDK3_2023-07.nc"), GridSeries.ofField("sws", "mm",
                "маса водосховищ після шляху GRACE (DDK3), липень 2023 р.", GRID, map),
                "SWS DDK3 2023-07", "DAHITI, HydroLAKES, Khilchevskyi et al. (2022)");

        // ---- Моделі суші і GWSA з відніманням SWS ----
        Map<LandModel, ModelStorage> models = new LinkedHashMap<>();
        for (LandModel m : LandModel.values()) {
            Path dir = HydroIT.modelDir(m);
            if (Files.isDirectory(dir) && !m.files(dir).isEmpty()) {
                models.put(m, ModelStorage.read(m, dir, REGION, HydroIT::masksOn).anomalies(RawCorrectedSeries.REF));
            }
        }
        try (PrintWriter sum = new PrintWriter(Files.newBufferedWriter(OUT.resolve("gwsa_sws_summary.txt"),
                StandardCharsets.UTF_8))) {
            sum.println("# GWSA без SWS (етап 1) і з відніманням SWS: k·(TWSA − SWS_f) − SM − SWE − CWS (_f) та"
                    + " k·TWSA − SWS − SM − SWE − CWS (_d); тренди за весь ряд, мм/рік; SWS_f у 07.2023, мм");
            sum.println("# фільтр регіон k тренд_без тренд_f тренд_d тренд_SWS_f тренд_SWS_d SWS_f_2023-07"
                    + " SWS_d_2023-07 тренд_f_мін тренд_f_макс");
            for (FilterChain c : chains) {
                Map<String, Double> gain = HydroIT.meanGain(c);
                for (String reg : masks05.keySet()) {
                    double[] swsF = SurfaceWater.regionSeries(dv, resp.get(c.name()).get(reg));
                    double[] swsD = SurfaceWater.regionSeries(dv, resp.get("DIRECT").get(reg));
                    double k = gain.get(reg);
                    Map<String, double[]> before = new LinkedHashMap<>();
                    Map<String, double[]> withF = new LinkedHashMap<>();
                    Map<String, double[]> withD = new LinkedHashMap<>();
                    for (Map.Entry<String, HydroIT.Grace> g : graceByChain.get(c.name()).entrySet()) {
                        double[] tw = onAxis(g.getValue(), reg, axis);
                        double[] twD = new double[tw.length];
                        for (int i = 0; i < tw.length; i++) {
                            twD[i] = tw[i] - swsD[i] / k;   // k·TWSA − SWS_d
                        }
                        for (Map.Entry<LandModel, ModelStorage> m : models.entrySet()) {
                            ModelStorage s = m.getValue();
                            double[] sm = s.aligned(reg, ModelStorage.Component.SM, axis);
                            double[] swe = s.aligned(reg, ModelStorage.Component.SWE, axis);
                            double[] cws = s.aligned(reg, ModelStorage.Component.CWS, axis);
                            String key = g.getKey() + "_" + m.getKey();
                            before.put(key, Gwsa.compute(tw, k, sm, swe, cws));
                            withF.put(key, Gwsa.compute(tw, k, sm, swe, cws, swsF));
                            withD.put(key, Gwsa.compute(twD, k, sm, swe, cws));
                        }
                    }
                    Gwsa.Ensemble eB = Gwsa.ensemble(new ArrayList<>(before.values()));
                    Gwsa.Ensemble eF = Gwsa.ensemble(new ArrayList<>(withF.values()));
                    Gwsa.Ensemble eD = Gwsa.ensemble(new ArrayList<>(withD.values()));
                    double tmin = Double.POSITIVE_INFINITY;
                    double tmax = Double.NEGATIVE_INFINITY;
                    for (double[] m : withF.values()) {
                        double v = HydroIT.trendAnnual(t, m)[0];
                        tmin = Math.min(tmin, v);
                        tmax = Math.max(tmax, v);
                    }
                    double trB = HydroIT.trendAnnual(t, eB.mean())[0];
                    double trF = HydroIT.trendAnnual(t, eF.mean())[0];
                    double trD = HydroIT.trendAnnual(t, eD.mean())[0];
                    sum.printf(Locale.ROOT, "%-6s %-22s %5.3f %7.2f %7.2f %7.2f %7.2f %7.2f %7.1f %7.1f %7.2f %7.2f%n",
                            c.name(), reg, k, trB, trF, trD, HydroIT.trendAnnual(t, swsF)[0],
                            HydroIT.trendAnnual(t, swsD)[0], swsF[jul23], swsD[jul23], tmin, tmax);
                    if (c.name().equals("DDK3")) {
                        writeSeries(OUT.resolve("gwsa_sws_" + reg + ".txt"), reg, t, swsF, swsD, eB, eF, withF);
                        if (reg.equals(StudyRegions.UKRAINE)) {
                            System.out.printf(Locale.ROOT, "Україна DDK3: тренд GWSA без SWS %.2f, з SWS_f %.2f, з SWS_d"
                                    + " %.2f мм/рік; SWS_f(07.2023) %.1f мм, SWS_d %.1f мм%n", trB, trF, trD,
                                    swsF[jul23], swsD[jul23]);
                            assertTrue(swsF[jul23] < -5 && swsF[jul23] > -40, "SWS_f України " + swsF[jul23]);
                            assertTrue(Math.abs(trF - trB) < 5, "зміна тренду " + (trF - trB));
                        }
                    }
                }
            }
        }
    }

    private static void writeSeries(Path file, String region, double[] t, double[] swsF, double[] swsD,
            Gwsa.Ensemble before, Gwsa.Ensemble with, Map<String, double[]> mem) throws IOException {
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(file, StandardCharsets.UTF_8))) {
            w.printf(Locale.ROOT, "# GWSA регіону %s з відніманням SWS, мм (DDK3, k — середнє GLDAS); аномалії відносно"
                    + " %.1f-%.3f%n", region, RawCorrectedSeries.REF.startYear(), RawCorrectedSeries.REF.endYear());
            w.println("# SWS_f — маса водосховищ шляхом GRACE, SWS_d — пряма; GWSA0 — етап 1 (без SWS); далі члени");
            w.print("# decimal_year SWS_f SWS_d GWSA0 mean spread min max count");
            mem.keySet().forEach(k -> w.print(" " + k));
            w.println();
            for (int k = 0; k < t.length; k++) {
                w.printf(Locale.ROOT, "%.4f %.2f %.2f %.2f %.2f %.2f %.2f %.2f %d", t[k], swsF[k], swsD[k],
                        before.mean()[k], with.mean()[k], with.spread()[k], with.min()[k], with.max()[k],
                        with.count()[k]);
                for (double[] m : mem.values()) {
                    w.printf(Locale.ROOT, " %.2f", m[k]);
                }
                w.println();
            }
        }
    }
}
