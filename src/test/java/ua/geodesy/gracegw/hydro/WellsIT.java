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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.CorrectedSeries;
import ua.geodesy.gracegw.corr.LoveNumbers;
import ua.geodesy.gracegw.corr.RawCorrectedSeries;
import ua.geodesy.gracegw.filter.DdkFilter;
import ua.geodesy.gracegw.filter.FilterChain;
import ua.geodesy.gracegw.io.EugmReader;
import ua.geodesy.gracegw.io.GridSeries;
import ua.geodesy.gracegw.io.NetcdfGridWriter;
import ua.geodesy.gracegw.io.Projections;
import ua.geodesy.gracegw.io.ShapefileReader;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ua.geodesy.gracegw.stats.Correlation;
import ua.geodesy.gracegw.stats.Seasonal;

/**
 * Порівняння GWSA (з відніманням SWS, етап 2) з рівнями свердловин EUGM у трьох регіонах: Західний Буг,
 * Східна Польща (правобережжя Вісли) і коло 250 км навколо Києва. Питома водовіддача — три варіанти:
 * Johnson (1967) за літологією, пористість GLHYMPS 2.0 і оцінка з даних. Запуск:
 * {@code ./mvnw test -Dtest=WellsIT}; без даних тест пропускається. Результати — у {@code data/processed/hydro/}:
 * {@code wells_inventory.txt}, {@code wells_summary.txt}, {@code wells_<регіон>.txt}, {@code wells_points.txt}.
 */
class WellsIT {

    static final Path EUGM = Path.of("data/raw/eugm");
    static final Path GLHYMPS = Path.of("data/raw/glhymps/GLHYMPS/GLHYMPS.shp");

    static final String WESTERN_BUG = Basin.WESTERN_BUG.code();
    static final String EAST_POLAND = "east_poland";
    static final String KYIV_DISC = "kyiv_250km";
    static final List<String> REGIONS = List.of(WESTERN_BUG, EAST_POLAND, KYIV_DISC);

    /**
     * Гирлові полігони HydroBASINS v1c рівня 08 правобережних приток Вісли (знайдено від контрольних точок на
     * річках униз за течією до злиття з Віслою; UP_AREA, км², і довідкові площі водозборів):
     * Нарев разом із Західним Бугом — 2080366370, 74 714 (≈ 75 тис.); Вепш — 2080390520, 10 256 (10,5 тис.);
     * Сян — 2080411950, 16 769 (16,9 тис.). Разом ≈ 102 тис. км² — масштаб, який розрізняє GRACE.
     */
    private static final long[] EAST_POLAND_OUTLETS = {2080366370L, 2080390520L, 2080411950L};

    /** Сума UP_AREA трьох гирлових полігонів, км², — довідкова площа маски Східної Польщі. */
    private static final double EAST_POLAND_AREA_KM2 = 74_714 + 10_256 + 16_769;

    /** Допуск площі маски на сітці 0,5° відносно довідкової (частка): маска грубіша за полігони. */
    private static final double AREA_TOLERANCE = 0.02;

    /** Центр кола навколо Києва (довгота, широта, градуси) і радіус, м — порівнянний з роздільністю DDK3. */
    private static final double[] KYIV_CENTRE = {30.52, 50.45};
    private static final double DISC_RADIUS_M = 250e3;
    private static final int DISC_VERTICES = 180;

    /** Префікси ідентифікаторів EUGM країн, що потрапляють у регіони (Україна, Польща). */
    private static final List<String> PREFIXES = List.of("UKR_", "PL_");

    /**
     * Стовпець літології IHME1500 рівня 3 у static.csv і пористість ×100 у GLHYMPS 2.0: у README набору поле
     * зветься Porosity_x100, але dBASE обмежує назву 10 символами, тож у .dbf воно — Porosity_x.
     */
    private static final String IHME_LEVEL3 = "ihme_level3";
    private static final String POROSITY = "Porosity_x";
    /**
     * Джерело полігона GLHYMPS 2.0 (README набору): 1 — GLHYMPS 1.0, 2 — карта пухких відкладів GUM, 0 — немає.
     * Пористість успадковано лише з GLHYMPS 1.0: у полігонах GUM поле дорівнює 0 — це «немає даних».
     */
    private static final String GUM_K = "GUM_K";

    /** Мінімальна кількість свердловин у регіоні для перевірки правдоподібності. */
    private static final int MIN_WELLS = 3;

    private static Map<String, List<Polygon>> polygons;

    /** Полігони регіонів: басейн Західного Бугу, три басейни правобережжя Вісли, коло ∩ Україна. */
    static synchronized Map<String, List<Polygon>> polygons() {
        if (polygons == null) {
            try {
                Basins b = Basins.read(HYDROBASINS);
                Set<Long> ep = new HashSet<>();
                for (long id : EAST_POLAND_OUTLETS) {
                    ep.addAll(b.upstream(id));
                }
                Map<String, List<Polygon>> p = new LinkedHashMap<>();
                p.put(WESTERN_BUG, b.polygons(b.upstream(Basin.WESTERN_BUG.outlet())));
                p.put(EAST_POLAND, b.polygons(ep));
                p.put(KYIV_DISC, List.of(disc()));
                p.put(StudyRegions.UKRAINE, StudyRegions.ukraine(NATURAL_EARTH));
                polygons = p;
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        return polygons;
    }

    /** Маски трьох регіонів на сітці {@code g} (підточки ≈ 0,05°); коло перетинається з Україною. */
    static Map<String, RegionMask> regions(GeographicGrid g) {
        double step = g.latNorthBound(0) - g.latSouthBound(0);
        int sub = Math.max(2, (int) Math.round(step / 0.05));
        Map<String, List<Polygon>> p = polygons();
        Map<String, RegionMask> out = new LinkedHashMap<>();
        out.put(WESTERN_BUG, RegionMask.of(g, sub, p.get(WESTERN_BUG)));
        out.put(EAST_POLAND, RegionMask.of(g, sub, p.get(EAST_POLAND)));
        out.put(KYIV_DISC, RegionMask.of(g, sub, p.get(KYIV_DISC), p.get(StudyRegions.UKRAINE)));
        return out;
    }

    /** Чи лежить точка в регіоні (для кола — ще й в Україні). */
    private static boolean inRegion(String reg, double lon, double lat) {
        Map<String, List<Polygon>> p = polygons();
        boolean in = p.get(reg).stream().anyMatch(q -> q.contains(lon, lat));
        return reg.equals(KYIV_DISC) ? in && p.get(StudyRegions.UKRAINE).stream().anyMatch(q -> q.contains(lon, lat)) : in;
    }

    /** Коло радіуса {@link #DISC_RADIUS_M} на сфері (пряма геодезична задача на сфері). */
    private static Polygon disc() {
        double lat0 = Math.toRadians(KYIV_CENTRE[1]);
        double lon0 = Math.toRadians(KYIV_CENTRE[0]);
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

    /** Відібрана свердловина: пункт, регіон, ряд рівня, літологія, діапазон Sy з літератури, пористість GLHYMPS. */
    private record Site(EugmReader.Point point, String region, SortedMap<YearMonth, Double> levels, String lithology,
                        Optional<SpecificYield.Range> literature, double porosity) {
    }

    @Test
    void wellsAgainstGrace() throws IOException {
        assumeTrue(Files.isDirectory(EUGM) && Files.exists(GLHYMPS) && Files.exists(NATURAL_EARTH)
                && Files.exists(HYDROBASINS) && Files.isDirectory(DDK_DIR) && Files.isDirectory(GLDAS)
                && Files.exists(SurfaceWaterIT.HYDROLAKES), "немає EUGM, GLHYMPS, меж, DDK, GLDAS або HydroLAKES");
        Files.createDirectories(OUT);

        // ---- Свердловини: відбір, регіони, літологія, пористість ----
        List<EugmReader.Point> pts = EugmReader.readPoints(EUGM.resolve("EUGM_mp.csv"),
                id -> PREFIXES.stream().anyMatch(id::startsWith));
        Map<String, String> region = new LinkedHashMap<>();
        for (EugmReader.Point p : pts) {
            for (String reg : REGIONS) {
                if (inRegion(reg, p.longitude(), p.latitude())) {
                    region.put(p.id(), reg);   // Західний Буг входить і в Східну Польщу: перший збіг — Західний Буг
                    break;
                }
            }
        }
        Map<String, SortedMap<YearMonth, Double>> levels = EugmReader.readLevels(EUGM.resolve("EUGM_gwl.csv"),
                region.keySet());
        Map<String, Map<String, String>> stat = EugmReader.readStatic(EUGM.resolve("static.csv"), region.keySet(),
                List.of(IHME_LEVEL3));
        List<EugmReader.Point> candidates = pts.stream().filter(p -> region.containsKey(p.id())).toList();
        double[][] cea = new double[candidates.size()][];
        for (int i = 0; i < cea.length; i++) {
            EugmReader.Point p = candidates.get(i);
            cea[i] = Projections.ceaForward(Projections.WGS84, 0.0, 0.0, Math.toRadians(p.latitude()),
                    Math.toRadians(p.longitude()));
        }
        List<List<ShapefileReader.ShapeRecord>> glh = ShapefileReader.readContaining(GLHYMPS, cea);
        List<Site> sites = new ArrayList<>();
        try (PrintWriter inv = new PrintWriter(Files.newBufferedWriter(OUT.resolve("wells_inventory.txt"),
                StandardCharsets.UTF_8))) {
            inv.println("# Свердловини EUGM у регіонах порівняння (Gomez et al., 2026): відбір, літологія IHME1500 (рівень 3),"
                    + " Sy за Johnson (1967) мін/центр/макс, пористість GLHYMPS 2.0; місяців — з 2002-04");
            inv.println("# id регіон довгота широта глибина тип місяців відібрано літологія Sy_мін Sy_центр Sy_макс пористість"
                    + " джерело_GLHYMPS (1 — GLHYMPS 1.0, 2 — GUM без пористості)");
            for (int i = 0; i < candidates.size(); i++) {
                EugmReader.Point p = candidates.get(i);
                SortedMap<YearMonth, Double> lv = levels.getOrDefault(p.id(), new java.util.TreeMap<>());
                int months = Wells.monthsSince(lv, HydroConstants.GRACE_FIRST_MONTH);
                boolean ok = Wells.usable(p) && months >= HydroConstants.WELL_MIN_MONTHS;
                String lith = stat.getOrDefault(p.id(), Map.of()).getOrDefault(IHME_LEVEL3, "");
                Optional<SpecificYield.Range> lit = SpecificYield.literature(lith);
                double por = Double.NaN;
                int source = 0;
                if (!glh.get(i).isEmpty()) {
                    Map<String, Object> at = glh.get(i).get(0).attributes();
                    double v = ((Number) at.get(POROSITY)).doubleValue();
                    source = ((Number) at.get(GUM_K)).intValue();
                    por = v > 0 ? v / HydroConstants.PERCENT : Double.NaN;   // 0 — немає даних (див. GUM_K)
                }
                inv.printf(Locale.ROOT, "%-22s %-14s %8.4f %8.4f %6.1f %-12s %4d %-3s %-24s %5.2f %6.3f %5.2f %5.2f %d%n",
                        p.id().replace(' ', '_'), region.get(p.id()), p.longitude(), p.latitude(), p.depth(),
                        p.aquiferType().isEmpty() ? "-" : p.aquiferType(), months, ok ? "так" : "ні",
                        lith.isEmpty() ? "-" : lith.replace(' ', '_'), lit.map(SpecificYield.Range::minimum).orElse(Double.NaN),
                        lit.map(SpecificYield.Range::central).orElse(Double.NaN),
                        lit.map(SpecificYield.Range::maximum).orElse(Double.NaN), por, source);
                if (ok) {
                    sites.add(new Site(p, region.get(p.id()), lv, lith, lit, por));
                }
            }
        }
        Map<String, Long> count = new LinkedHashMap<>();
        REGIONS.forEach(r -> count.put(r, sites.stream().filter(s -> s.region().equals(r)).count()));
        System.out.println("Відібрано свердловин: " + count);
        REGIONS.forEach(r -> assertTrue(count.get(r) >= MIN_WELLS, "замало свердловин у " + r + ": " + count.get(r)));

        // ---- GRACE, SWS шляхом GRACE, моделі, k ----
        Map<String, RegionMask> masks05 = regions(GRID);
        Path maskDir = OUT.resolve("masks");
        Files.createDirectories(maskDir);
        for (String reg : List.of(EAST_POLAND, KYIV_DISC)) {
            NetcdfGridWriter.write(maskDir.resolve(reg + ".nc"), GridSeries.ofField("mask", "1",
                    "частка площі клітинки в регіоні " + reg, GRID, masks05.get(reg).fractions()),
                    "Маска регіону " + reg, "HydroBASINS v1c lev08, Natural Earth 10m admin-0 (UKR)");
            System.out.printf(Locale.ROOT, "%-14s площа маски %8.0f км²%n", reg, masks05.get(reg).area() / 1e6);
        }
        assertEquals(EAST_POLAND_AREA_KM2, masks05.get(EAST_POLAND).area() / 1e6, AREA_TOLERANCE * EAST_POLAND_AREA_KM2,
                "площа Східної Польщі");
        Map<String, RegionMask> fine = regions(SurfaceWaterIT.FINE);
        CorrectedSeries.Series csr = HydroIT.csr();
        double[] ewh = RawCorrectedSeries.ewhWeights(LoveNumbers.Set.LOADDEF2019, csr.radius(), NMAX);
        List<FilterChain> chains = List.of(FilterChain.ddk(DdkFilter.Level.DDK3, DDK_DIR),
                FilterChain.ddk(DdkFilter.Level.DDK2, DDK_DIR), FilterChain.gauss(300e3));
        Map<Reservoir, List<double[][]>> rings = SurfaceWaterIT.rings();
        Map<String, Map<String, Map<Reservoir, Double>>> resp = new LinkedHashMap<>();
        for (Reservoir r : Reservoir.values()) {
            double[][] layer = SurfaceWater.unitLayer(RegionMask.of(SurfaceWaterIT.FINE, 4, List.of(Polygon.of(rings.get(r)))));
            for (FilterChain c : chains) {
                double[][] f = SurfaceWater.throughGracePath(layer, SurfaceWaterIT.FINE, GRID, c, ewh, csr.radius(), NMAX);
                for (String reg : REGIONS) {
                    resp.computeIfAbsent(c.name(), k -> new LinkedHashMap<>())
                            .computeIfAbsent(reg, k -> new EnumMap<>(Reservoir.class)).put(r, masks05.get(reg).mean(f));
                }
            }
            for (String reg : REGIONS) {
                resp.computeIfAbsent("DIRECT", k -> new LinkedHashMap<>())
                        .computeIfAbsent(reg, k -> new EnumMap<>(Reservoir.class)).put(r, fine.get(reg).mean(layer));
            }
        }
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
        Map<Reservoir, double[]> dv = SurfaceWaterIT.volumes(axis, Reservoir.KAKHOVKA_RESIDUAL_KM3);
        Map<LandModel, ModelStorage> models = new LinkedHashMap<>();
        for (LandModel m : LandModel.values()) {
            Path dir = HydroIT.modelDir(m);
            if (Files.isDirectory(dir) && !m.files(dir).isEmpty()) {
                models.put(m, ModelStorage.read(m, dir, REGION, WellsIT::regions).anomalies(RawCorrectedSeries.REF));
            }
        }

        // ---- Ряди свердловин регіонів (аномалії, м; z-оцінки) ----
        Map<String, double[]> headMean = new LinkedHashMap<>();
        Map<String, double[]> zMean = new LinkedHashMap<>();
        Map<String, Map<Site, double[]>> siteZ = new LinkedHashMap<>();
        for (String reg : REGIONS) {
            List<double[]> h = new ArrayList<>();
            List<double[]> z = new ArrayList<>();
            Map<Site, double[]> byWell = new LinkedHashMap<>();
            for (Site s : sites) {
                if (s.region().equals(reg)) {
                    double[] a = Wells.anomaly(axis, Wells.onAxis(s.levels(), axis), RawCorrectedSeries.REF).values();
                    h.add(a);
                    double[] za = Wells.zScore(a);
                    z.add(za);
                    byWell.put(s, za);
                }
            }
            headMean.put(reg, Wells.regionMean(h));
            zMean.put(reg, Wells.regionMean(z));
            siteZ.put(reg, byWell);
        }

        // ---- Порівняння для трьох фільтрів ----
        try (PrintWriter sum = new PrintWriter(Files.newBufferedWriter(OUT.resolve("wells_summary.txt"),
                StandardCharsets.UTF_8));
                PrintWriter pw = new PrintWriter(Files.newBufferedWriter(OUT.resolve("wells_points.txt"),
                        StandardCharsets.UTF_8))) {
            sum.println("# GWSA (k·(TWSA − SWS_f) − SM − SWE − CWS, середнє 12 членів) проти середнього свердловин EUGM;"
                    + " r — кореляція z-оцінок (n_eff за Bartlett, 1935; Afyouni et al., 2019), _ds — без сезонного ходу, _dt — без сезонного ходу"
                    + " і лінійного тренду;"
                    + " запізнення: додатне — свердловини пізніше; тренди 2002–2026: GWSA мм/рік, свердловини м/рік;"
                    + " Sy: fit — регресія, amp — річні амплітуди, lit — Johnson (1967) центр [мін…макс], glh — медіана"
                    + " пористості GLHYMPS 2.0 за свердловинами, де вона є (n_glh)");
            sum.println("# фільтр регіон свердловин k місяців r p n_eff r_ds p_ds запізнення r_запізн тренд_GWSA"
                    + " тренд_свердл Sy_fit Sy_amp Sy_lit Sy_lit_мін Sy_lit_макс Sy_glh n_glh r_dt p_dt n_eff_dt");
            pw.println("# Кореляція z-оцінок кожної свердловини з GWSA регіону (DDK3): з сезонним ходом і без нього");
            pw.println("# id регіон довгота широта r r_ds місяців r_dt");
            for (FilterChain c : chains) {
                Map<String, Double> gain = HydroIT.meanGain(c, WellsIT::regions);
                for (String reg : REGIONS) {
                    double k = gain.get(reg);
                    double[] swsF = SurfaceWater.regionSeries(dv, resp.get(c.name()).get(reg));
                    List<double[]> members = new ArrayList<>();
                    for (HydroIT.Grace g : graceByChain.get(c.name()).values()) {
                        double[] tw = onAxis(g, reg, axis);
                        for (ModelStorage s : models.values()) {
                            members.add(Gwsa.compute(tw, k, s.aligned(reg, ModelStorage.Component.SM, axis),
                                    s.aligned(reg, ModelStorage.Component.SWE, axis),
                                    s.aligned(reg, ModelStorage.Component.CWS, axis), swsF));
                        }
                    }
                    double[] gwsa = Gwsa.ensemble(members).mean();
                    double[] zg = Wells.zScore(gwsa);
                    double[] zw = zMean.get(reg);
                    double[] hw = headMean.get(reg);
                    Correlation.Result r = Correlation.pearson(axis, zg, zw);
                    double[] zgDs = Seasonal.removeClimatology(axis, zg);
                    double[] zwDs = Seasonal.removeClimatology(axis, zw);
                    Correlation.Result rDs = Correlation.pearson(axis, zgDs, zwDs);
                    // без сезону і без лінійного тренду: лише міжрічна мінливість навколо тренду
                    Correlation.Result rDt = Correlation.pearson(axis, Seasonal.removeTrend(t, zgDs),
                            Seasonal.removeTrend(t, zwDs));
                    Correlation.Lag lag = Correlation.bestLag(axis, zgDs, zwDs, HydroConstants.WELL_MAX_LAG_MONTHS);
                    double syFit = SpecificYield.fit(gwsa, hw);
                    double syAmp = SpecificYield.fitAnnualAmplitude(axis, gwsa, hw);
                    List<Site> rs = sites.stream().filter(s -> s.region().equals(reg)).toList();
                    double litC = rs.stream().flatMap(s -> s.literature().stream()).mapToDouble(SpecificYield.Range::central)
                            .average().orElse(Double.NaN);
                    double litMin = rs.stream().flatMap(s -> s.literature().stream()).mapToDouble(SpecificYield.Range::minimum)
                            .min().orElse(Double.NaN);
                    double litMax = rs.stream().flatMap(s -> s.literature().stream()).mapToDouble(SpecificYield.Range::maximum)
                            .max().orElse(Double.NaN);
                    double[] glhAll = rs.stream().mapToDouble(Site::porosity).filter(v -> !Double.isNaN(v)).toArray();
                    double glhMed = median(glhAll);
                    sum.printf(Locale.ROOT, "%-5s %-14s %3d %5.3f %4d %6.3f %8.2e %6.1f %6.3f %8.2e %3d %6.3f %7.2f %7.3f"
                                    + " %6.3f %6.3f %6.3f %5.2f %5.2f %5.2f %3d %6.3f %8.2e %6.1f%n", c.name(), reg, rs.size(), k, r.n(), r.r(), r.p(),
                            r.effectiveN(), rDs.r(), rDs.p(), lag.lag(), lag.r(), HydroIT.trendAnnual(t, gwsa)[0],
                            HydroIT.trendAnnual(t, hw)[0], syFit, syAmp, litC, litMin, litMax, glhMed, glhAll.length, rDt.r(), rDt.p(), rDt.effectiveN());
                    if (c.name().equals("DDK3")) {
                        System.out.printf(Locale.ROOT, "%s: свердловин %d, r %.2f (без сезону %.2f, p %.2g; і без тренду %.2f,"
                                + " p %.2g), запізнення %d, Sy fit %.3f amp %.3f lit %.2f glh %.2f%n", reg, rs.size(), r.r(),
                                rDs.r(), rDs.p(), rDt.r(), rDt.p(), lag.lag(), syFit, syAmp, litC, glhMed);
                        assertTrue(r.n() >= HydroConstants.WELL_MIN_MONTHS, "спільних місяців " + r.n());
                        assertTrue(Double.isFinite(syFit) && Double.isFinite(syAmp), "Sy " + syFit + " " + syAmp);
                        for (Map.Entry<Site, double[]> e : siteZ.get(reg).entrySet()) {
                            EugmReader.Point p = e.getKey().point();
                            Correlation.Result rw = Correlation.pearson(axis, zg, e.getValue());
                            Correlation.Result rwDs = Correlation.pearson(axis, zgDs,
                                    Seasonal.removeClimatology(axis, e.getValue()));
                            double[] wDs = Seasonal.removeClimatology(axis, e.getValue());
                            Correlation.Result rwDt = Correlation.pearson(axis, Seasonal.removeTrend(t, zgDs),
                                    Seasonal.removeTrend(t, wDs));
                            pw.printf(Locale.ROOT, "%-22s %-14s %8.4f %8.4f %6.3f %6.3f %4d %6.3f%n", p.id().replace(' ', '_'),
                                    reg, p.longitude(), p.latitude(), rw.r(), rwDs.r(), rw.n(), rwDt.r());
                        }
                        writeSeries(OUT.resolve("wells_" + reg + ".txt"), reg, t, gwsa, zg, zw, hw, syFit, litC, glhMed);
                    }
                }
            }
        }
    }

    private static double median(double[] v) {
        if (v.length == 0) {
            return Double.NaN;
        }
        double[] s = v.clone();
        java.util.Arrays.sort(s);
        return s.length % 2 == 1 ? s[s.length / 2] : 0.5 * (s[s.length / 2 - 1] + s[s.length / 2]);
    }

    static double[] onAxis(HydroIT.Grace g, String region, List<YearMonth> axis) {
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

    /** Ряд регіону: GWSA, мм; z-оцінки; середня аномалія свердловин, м; рівень за GWSA для трьох Sy, м. */
    private static void writeSeries(Path file, String region, double[] t, double[] gwsa, double[] zg, double[] zw,
                                    double[] hw, double syFit, double syLit, double syGlh) throws IOException {
        double[] hFit = SpecificYield.toHead(gwsa, syFit);
        double[] hLit = SpecificYield.toHead(gwsa, syLit);
        double[] hGlh = SpecificYield.toHead(gwsa, syGlh);
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(file, StandardCharsets.UTF_8))) {
            w.printf(Locale.ROOT, "# Регіон %s, DDK3: GWSA (мм, з відніманням SWS_f), z-оцінки GWSA і середнього свердловин,"
                    + " середня аномалія рівня свердловин (м), рівень за GWSA/Sy (м) для Sy_fit = %.3f, Sy_lit = %.3f,"
                    + " Sy_glh = %.3f%n", region, syFit, syLit, syGlh);
            w.println("# decimal_year GWSA zGWSA zWells dHwells dH_fit dH_lit dH_glh");
            for (int k = 0; k < t.length; k++) {
                w.printf(Locale.ROOT, "%.4f %8.2f %7.3f %7.3f %7.3f %7.3f %7.3f %7.3f%n", t[k], gwsa[k], zg[k], zw[k], hw[k],
                        hFit[k], hLit[k], hGlh[k]);
            }
        }
    }
}
