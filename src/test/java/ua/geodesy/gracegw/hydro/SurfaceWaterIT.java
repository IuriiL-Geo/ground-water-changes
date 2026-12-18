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

    /** Регіон «нижній Дніпро»: басейн Дніпра нижче створу Дніпровської ГЕС (Запоріжжя). */
    static final String LOWER_DNIPRO = "lower_dnipro";

    /** Регіон «коло 250 км» навколо колишнього Каховського водосховища в межах України. */
    static final String KAKHOVKA_DISC = "kakhovka_250km";

    /** Точка у верхньому б'єфі Дніпровської ГЕС (Дніпровське водосховище), градуси: довгота, широта. */
    private static final double[] DNIPRO_HPP_UPSTREAM = {35.12, 47.90};

    /** Середина Каховського водосховища (між греблею і Запоріжжям), градуси: довгота, широта. */
    private static final double[] KAKHOVKA_CENTRE = {34.2, 47.35};

    /**
     * Радіус кола навколо водосховища, м: порівнянний із просторовою роздільністю GRACE після DDK3
     * (~250–300 км), тож регіон охоплює основну частину відфільтрованого сигналу водосховища.
     */
    private static final double DISC_RADIUS_M = 250e3;

    /** Кількість вершин кола. */
    private static final int DISC_VERTICES = 180;

    private static List<Polygon> ukraine;
    private static List<Polygon> lowerDnipro;

    /**
     * Маски регіонів етапу 1 ({@link HydroIT#masksOn}) і двох регіонів аналізу події 2023 р.: нижній Дніпро
     * (upstream(гирло) мінус upstream(створ Дніпровської ГЕС), HydroBASINS) і коло 250 км ∩ Україна.
     */
    static synchronized Map<String, RegionMask> regions(GeographicGrid g) {
        try {
            if (ukraine == null) {
                ukraine = StudyRegions.ukraine(NATURAL_EARTH);
                Basins b = Basins.read(HYDROBASINS);
                java.util.Set<Long> ids = new java.util.HashSet<>(b.upstream(Basin.DNIPRO.outlet()));
                ids.removeAll(b.upstream(b.polygonAt(DNIPRO_HPP_UPSTREAM[0], DNIPRO_HPP_UPSTREAM[1]).orElseThrow()));
                lowerDnipro = b.polygons(ids);
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        double step = g.latNorthBound(0) - g.latSouthBound(0);
        int sub = Math.max(2, (int) Math.round(step / 0.05));
        Map<String, RegionMask> out = new LinkedHashMap<>(HydroIT.masksOn(g));
        out.put(LOWER_DNIPRO, RegionMask.of(g, sub, lowerDnipro));
        out.put(KAKHOVKA_DISC, RegionMask.of(g, sub, List.of(disc()), ukraine));
        return out;
    }

    /** Коло радіуса {@link #DISC_RADIUS_M} на сфері (точки за формулою прямої геодезичної задачі на сфері). */
    private static Polygon disc() {
        double lat0 = Math.toRadians(KAKHOVKA_CENTRE[1]);
        double lon0 = Math.toRadians(KAKHOVKA_CENTRE[0]);
        double d = DISC_RADIUS_M / HydroConstants.EARTH_MEAN_RADIUS;
        double[][] ring = new double[2][DISC_VERTICES + 1];
        for (int i = 0; i <= DISC_VERTICES; i++) {
            double az = 2 * Math.PI * (i % DISC_VERTICES) / DISC_VERTICES;
            double lat = Math.asin(Math.sin(lat0) * Math.cos(d) + Math.cos(lat0) * Math.sin(d) * Math.cos(az));
            double lon = lon0 + Math.atan2(Math.sin(az) * Math.sin(d) * Math.cos(lat0),
                    Math.cos(d) - Math.sin(lat0) * Math.sin(lat));
            ring[0][i] = Math.toDegrees(lon);
            ring[1][i] = Math.toDegrees(lat);
        }
        return Polygon.of(List.<double[][]>of(ring));
    }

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
        Map<String, RegionMask> fineMasks = regions(FINE);
        Map<String, RegionMask> masks05 = regions(GRID);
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
                models.put(m, ModelStorage.read(m, dir, REGION, SurfaceWaterIT::regions).anomalies(RawCorrectedSeries.REF));
            }
        }
        try (PrintWriter sum = new PrintWriter(Files.newBufferedWriter(OUT.resolve("gwsa_sws_summary.txt"),
                StandardCharsets.UTF_8));
                PrintWriter ev = new PrintWriter(Files.newBufferedWriter(OUT.resolve("kakhovka2023.txt"),
                        StandardCharsets.UTF_8));
                PrintWriter ch = new PrintWriter(Files.newBufferedWriter(OUT.resolve("kakhovka2023_change.txt"),
                        StandardCharsets.UTF_8))) {
            ch.println("# Аномалія сезонної зміни (липень–серпень мінус квітень–травень) 2023 р. відносно інших років"
                    + " GRACE і GRACE-FO, мм; DDK3; aX — середнє членів ансамблю, iaX — міжрічне СКВ зміни (шум оцінки)");
            ch.println("# регіон k років aT iaT aS aM iaM aG sdG iaG   (aG = aT − aS − aM; sdG — розкид членів)");
            ev.printf(Locale.ROOT, "# Відхилення від моделі «до події» (зсув, тренд, 1 і 2 цикли/рік; %s…%s), мм; DDK3;"
                    + " ансамбль %d центри × %d моделі%n", Kakhovka2023.FIT_START, Kakhovka2023.EVENT_MONTH.minusMonths(1),
                    HydroIT.centres().size(), models.size());
            ev.println("# dT = відхилення k·TWSA, dS = k·SWS_f, dM = SM+SWE+CWS, dG = GWSA = dT − dS − dM (середні"
                    + " ансамблю); sdG — розкид членів; rsdG — СКВ залишків моделі GWSA (середнє членів)");
            ev.println("# регіон k вікно місяців dT dS dM dG sdG rsdG");
            sum.println("# GWSA без SWS (етап 1) і з відніманням SWS: k·(TWSA − SWS_f) − SM − SWE − CWS (_f) та"
                    + " k·TWSA − SWS − SM − SWE − CWS (_d); тренди за весь ряд, мм/рік; SWS_f у 07.2023, мм");
            sum.println("# фільтр регіон k тренд_без тренд_f тренд_d тренд_SWS_f тренд_SWS_d SWS_f_2023-07"
                    + " SWS_d_2023-07 тренд_f_мін тренд_f_макс");
            for (FilterChain c : chains) {
                Map<String, Double> gain = HydroIT.meanGain(c, SurfaceWaterIT::regions);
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
                        event(ev, ch, reg, k, axis, t, graceByChain.get(c.name()), models, swsF);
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

    /** Вікна усереднення відхилень після події: перший рік і решта ряду. */
    private static final YearMonth[][] WINDOWS = {{YearMonth.of(2023, 7), YearMonth.of(2024, 6)},
        {YearMonth.of(2024, 7), YearMonth.of(2026, 12)}};

    /** Аналіз події 2023 р. для регіону: відхилення складників за членами ансамблю, таблиця і ряд. */
    /**
     * Аномалії сезонної зміни членів: середнє членів, розкид членів (дільник n − 1), середнє міжрічне СКВ
     * членів, кількість інших років.
     */
    private static double[] changeStats(List<YearMonth> axis, List<double[]> members) {
        double[] a = new double[members.size()];
        double sd = 0;
        int years = 0;
        for (int i = 0; i < a.length; i++) {
            Kakhovka2023.ChangeAnomaly c = Kakhovka2023.changeAnomaly(axis, members.get(i));
            a[i] = c.anomaly();
            sd += c.otherYearsSd() / a.length;
            years = c.otherYears();
        }
        double mean = java.util.Arrays.stream(a).average().orElseThrow();
        double spread = a.length > 1 ? Math.sqrt(java.util.Arrays.stream(a).map(x -> (x - mean) * (x - mean)).sum()
                / (a.length - 1)) : 0.0;
        return new double[] {mean, spread, sd, years};
    }

    private static void event(PrintWriter ev, PrintWriter ch, String reg, double k, List<YearMonth> axis, double[] t,
            Map<String, HydroIT.Grace> grace, Map<LandModel, ModelStorage> models, double[] swsF) throws IOException {
        double[] kS = new double[swsF.length];
        for (int i = 0; i < kS.length; i++) {
            kS[i] = k * swsF[i];
        }
        Kakhovka2023.Departure dS = Kakhovka2023.departure(axis, kS);
        List<double[]> dT = new ArrayList<>();
        List<double[]> dM = new ArrayList<>();
        List<double[]> dG = new ArrayList<>();
        List<double[]> yT = new ArrayList<>();
        List<double[]> yG = new ArrayList<>();
        List<double[]> yM = new ArrayList<>();
        double rsd = 0;
        for (HydroIT.Grace g : grace.values()) {
            double[] tw = onAxis(g, reg, axis);
            double[] ktw = new double[tw.length];
            for (int i = 0; i < tw.length; i++) {
                ktw[i] = k * tw[i];
            }
            Kakhovka2023.Departure d = Kakhovka2023.departure(axis, ktw);
            dT.add(d.departure());
            yT.add(ktw);
            for (ModelStorage s : models.values()) {
                double[] sm = s.aligned(reg, ModelStorage.Component.SM, axis);
                double[] swe = s.aligned(reg, ModelStorage.Component.SWE, axis);
                double[] cws = s.aligned(reg, ModelStorage.Component.CWS, axis);
                double[] m = new double[sm.length];
                for (int i = 0; i < m.length; i++) {
                    m[i] = sm[i] + swe[i] + cws[i];
                }
                dM.add(Kakhovka2023.departure(axis, m).departure());
                yM.add(m);
                double[] gw = Gwsa.compute(tw, k, sm, swe, cws, swsF);
                Kakhovka2023.Departure dg = Kakhovka2023.departure(axis, gw);
                dG.add(dg.departure());
                yG.add(gw);
                rsd += dg.residualSd();
            }
        }
        rsd /= dG.size();
        Gwsa.Ensemble eT = Gwsa.ensemble(dT);
        Gwsa.Ensemble eM = Gwsa.ensemble(dM);
        Gwsa.Ensemble eG = Gwsa.ensemble(dG);
        for (YearMonth[] w : WINDOWS) {
            int n = 0;
            for (YearMonth m : axis) {
                n += !m.isBefore(w[0]) && !m.isAfter(w[1]) ? 1 : 0;
            }
            double[] perMember = dG.stream().mapToDouble(x -> Kakhovka2023.mean(axis, x, w[0], w[1])).toArray();
            double mean = java.util.Arrays.stream(perMember).average().orElse(Double.NaN);
            double sd = Math.sqrt(java.util.Arrays.stream(perMember).map(x -> (x - mean) * (x - mean)).sum()
                    / (perMember.length - 1));
            ev.printf(Locale.ROOT, "%-22s %5.3f %s…%s %3d %7.1f %7.1f %7.1f %7.1f %6.1f %6.1f%n", reg, k, w[0], w[1], n,
                    Kakhovka2023.mean(axis, eT.mean(), w[0], w[1]), Kakhovka2023.mean(axis, dS.departure(), w[0], w[1]),
                    Kakhovka2023.mean(axis, eM.mean(), w[0], w[1]), mean, sd, rsd);
        }
        // Аномалія сезонної зміни «квітень–травень → липень–серпень» 2023 р. відносно інших років.
        double[] aT = changeStats(axis, yT);
        double[] aM = changeStats(axis, yM);
        double[] aG = changeStats(axis, yG);
        Kakhovka2023.ChangeAnomaly aS = Kakhovka2023.changeAnomaly(axis, kS);
        ch.printf(Locale.ROOT, "%-22s %5.3f %3d %7.1f %6.1f %7.1f %7.1f %6.1f %7.1f %6.1f %6.1f%n", reg, k, (int) aG[3],
                aT[0], aT[2], aS.anomaly(), aM[0], aM[2], aG[0], aG[1], aG[2]);
        if (reg.equals(LOWER_DNIPRO) || reg.equals(KAKHOVKA_DISC) || reg.equals(StudyRegions.UKRAINE)
                || reg.equals("pivdennyi_buh") || reg.equals("siverskyi_donets") || reg.equals("dnister")) {
            double[] mT = Gwsa.ensemble(yT).mean();
            double[] mG = Gwsa.ensemble(yG).mean();
            try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve("kakhovka2023_" + reg + ".txt"),
                    StandardCharsets.UTF_8))) {
                w.printf(Locale.ROOT, "# Подія 2023 р., регіон %s, DDK3, k = %.3f; мм; модель — %s…%s%n", reg, k,
                        Kakhovka2023.FIT_START, Kakhovka2023.EVENT_MONTH.minusMonths(1));
                w.println("# decimal_year kTWSA kTWSA_model kSWS_f GWSA GWSA_model dT dS dM dG sdG");
                for (int i = 0; i < t.length; i++) {
                    if (axis.get(i).isBefore(Kakhovka2023.FIT_START)) {
                        continue;
                    }
                    w.printf(Locale.ROOT, "%.4f %.2f %.2f %.2f %.2f %.2f %.2f %.2f %.2f %.2f %.2f%n", t[i], mT[i],
                            mT[i] - eT.mean()[i], kS[i], mG[i], mG[i] - eG.mean()[i], eT.mean()[i], dS.departure()[i],
                            eM.mean()[i], eG.mean()[i], eG.spread()[i]);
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
