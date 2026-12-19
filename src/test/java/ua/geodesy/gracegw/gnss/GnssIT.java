package ua.geodesy.gracegw.gnss;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.CorrectedSeries;
import ua.geodesy.gracegw.corr.LoveNumbers;
import ua.geodesy.gracegw.corr.RawCorrectedSeries;
import ua.geodesy.gracegw.filter.DdkFilter;
import ua.geodesy.gracegw.filter.FilterChain;
import ua.geodesy.gracegw.hydro.Basin;
import ua.geodesy.gracegw.hydro.Basins;
import ua.geodesy.gracegw.hydro.LandModel;
import ua.geodesy.gracegw.hydro.Polygon;
import ua.geodesy.gracegw.hydro.StudyRegions;
import ua.geodesy.gracegw.io.DecimalYear;
import ua.geodesy.gracegw.io.GsmCatalog;
import ua.geodesy.gracegw.io.GsmFile;
import ua.geodesy.gracegw.io.GsmFileName;
import ua.geodesy.gracegw.io.GridSeries;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ua.geodesy.gracegw.io.GsmReader;
import ua.geodesy.gracegw.io.NetcdfGridReader;
import ua.geodesy.gracegw.io.NglReader;
import ua.geodesy.gracegw.stats.Correlation;
import ua.geodesy.gracegw.stats.HarmonicFit;
import ua.geodesy.gracegw.stats.Seasonal;

/**
 * Гіпотеза Г1 (план, розд. 2): вертикальні зміщення ГНСС-станцій України й прикордоння (ряди NGL, IGS20) після
 * вилучення неприпливного атмосферного й океанічного навантаження (GAC) проти прогнозу за GRACE/GRACE-FO
 * (CSR, JPL, GFZ, DDK3; чутливість — DDK2, Гаус 300 км) і за моделями суші GLDAS (Noah, CLSM, VIC).
 * Контроль очищення — еталонні ряди Klos et al. (2026); зіставлення з роботами НУЛП (Forostyna et al., 2026).
 * Вихід — {@code data/processed/gnss/}.
 */
class GnssIT {

    static final Path RAW = Path.of("data/raw");
    static final Path NGL = RAW.resolve("ngl");
    static final Path GAC = RAW.resolve("gac");
    static final Path KLOS = RAW.resolve("klos_gnss/unzipped/Benchmarks seasonal");
    static final Path DDK_DIR = RAW.resolve("ddk");
    static final Path GLDAS = RAW.resolve("gldas");
    static final Path LOVE = RAW.resolve("love/LoadDef/lln_PREM.txt");
    static final Path NATURAL_EARTH = RAW.resolve(
            "boundaries/ne_10m_admin_0_countries_ukr/ne_10m_admin_0_countries_ukr.shp");
    static final Path HYDROBASINS = RAW.resolve("hydrobasins/hybas_eu_lev08_v1c/hybas_eu_lev08_v1c.shp");
    /** Області Natural Earth admin-1: країна станції ({@link GnssConstants#EXCLUDED_COUNTRIES}). */
    static final Path ADMIN1 = RAW.resolve(
            "boundaries_admin1/ne_10m_admin_1_states_provinces/ne_10m_admin_1_states_provinces.shp");
    static final Path OUT = Path.of("data/processed/gnss");
    /**
     * Сучасна швидкість вертикального зміщення GIA за ICE-6G_D (VM5a), мм/рік, сітка 0,2° (Peltier et al., 2018;
     * scripts/download/gia_drad.sh): для порівняння трендів ГНСС (містять GIA) з прогнозом GRACE (без GIA).
     */
    static final Path GIA_UP = RAW.resolve("gia/drad.12mgrid_512.nc");
    static final String GIA_UP_VARIABLE = "Drad_250";

    /** Рамка області обчислень, як у модулі hydro: 43–58° пн. ш., 16–42° сх. д. */
    static final double LAT_S = 43;
    static final double LAT_N = 58;
    static final double LON_W = 16;
    static final double LON_E = 42;
    /** Степінь GRACE (BA01) і моделей суші; GAC — до 180. */
    static final int NMAX = 60;
    static final int NMAX_GAC = 180;
    /** Добові розв'язки беруться з початку місії GRACE. */
    static final LocalDate FIRST_DAY = LocalDate.of(2002, 1, 1);
    /**
     * Система відліку зміщень: CM. Розв'язки NGL IGS20 пов'язані з миттєвим центром мас (ngl.acn.IGS20.txt).
     * Наш ряд ГНСС − GAC (IGS20) має річну амплітуду на ≈ 3,5 мм більшу, ніж сезонний складник Klos et al. (2026)
     * з рядів NGL у IGS14; прогноз GRACE у CM відтворює амплітуду IGS20, у CF — ні (рішення 18.12.2026,
     * docs/decisions.md). CF — для порівняння.
     */
    static final LoveNumbers.Frame FRAME = LoveNumbers.Frame.CM;
    /** Опорна епоха трендів (на відношення і фази не впливає). */
    static final double T_REF = 2015.0;
    /** Захід України для зіставлення з GeoTerrace: на захід від 27° сх. д. (Forostyna et al., 2026, рис. 1). */
    static final double WEST_UKRAINE_MAX_LON = 27.0;
    /** Критерій Г1 (пропозиція плану): відношення амплітуд 0,5–2 і |різниця фаз| ≤ 30 діб. */
    static final double G1_RATIO_MIN = 0.5;
    static final double G1_RATIO_MAX = 2.0;
    static final double G1_PHASE_DAYS = 30.0;
    /** Різниця фаз, з якою порівнюються тези GeoTerrace-2026 (Forostyna et al.). */
    static final double NULP_PHASE_DAYS = 15.0;
    /** Контроль Klos: їхні ряди закінчуються 2023 р. */
    static final YearMonth KLOS_LAST = YearMonth.of(2023, 12);
    /** Подія грудня 2019 р. (Brusak, Tretyak, 2020, 2021). */
    static final YearMonth DEC2019 = YearMonth.of(2019, 12);
    private static final double MJD_OF_FIRST = ChronoUnit.DAYS.between(LocalDate.of(1858, 11, 17), FIRST_DAY);

    /** Станція після очищення. */
    record Station(String site, double lat, double lon, boolean ukraine, String basin, StationSeries.Cleaned c,
            StationSeries.Monthly monthly, int days) {
    }

    @Test
    void gnssAgainstGraceAndModels() throws IOException {
        Path ngl = latestDir(NGL);
        assumeTrue(ngl != null && Files.isDirectory(GAC.resolve("RL06")) && Files.isDirectory(DDK_DIR)
                && Files.exists(LOVE) && Files.exists(NATURAL_EARTH) && Files.exists(ADMIN1),
                "немає даних NGL, GAC, DDK або меж (scripts/download/boundaries.sh)");
        Files.createDirectories(OUT);

        // ---- 1. Станції: рамка, наявний tenv3, ≥ 5 років після 2002 р. ----
        List<Polygon> ukraine = StudyRegions.ukraine(NATURAL_EARTH);
        Basins basins = Files.exists(HYDROBASINS) ? Basins.read(HYDROBASINS) : null;
        Map<String, List<NglReader.Step>> steps = NglReader.readSteps(ngl.resolve("steps.txt"));
        List<Station> stations = new ArrayList<>();
        Map<String, String> rejected = new LinkedHashMap<>();
        List<NglReader.Station> inBox = new ArrayList<>();
        for (NglReader.Station h : NglReader.readHoldings(ngl.resolve("DataHoldings.txt"))) {
            if (h.latitude() >= LAT_S && h.latitude() <= LAT_N && h.longitude() >= LON_W && h.longitude() <= LON_E
                    && Files.exists(ngl.resolve("tenv3").resolve(h.site() + ".tenv3"))) {
                inBox.add(h);
            }
        }
        List<String> iso = StudyRegions.isoCodes(ADMIN1,
                inBox.stream().map(h -> new double[] {h.longitude(), h.latitude()}).toArray(double[][]::new));
        int excluded = 0;
        Map<String, String> limited = new LinkedHashMap<>();
        for (int i = 0; i < inBox.size(); i++) {
            NglReader.Station h = inBox.get(i);
            Path f = ngl.resolve("tenv3").resolve(h.site() + ".tenv3");
            String country = StudyRegions.country(iso.get(i));
            if (country != null && GnssConstants.EXCLUDED_COUNTRIES.contains(country)) {
                excluded++;
                rejected.put(h.site(), "країна " + country + ": дані не використовуються (GnssConstants.EXCLUDED_COUNTRIES)");
                continue;
            }
            NglReader.Tenv3 s = NglReader.readTenv3(f);
            int from = 0;
            while (from < s.mjd().length && s.mjd()[from] < MJD_OF_FIRST) {
                from++;
            }
            // Тимчасово окупована територія України: лише спостереження до початку окупації.
            int to = s.mjd().length;
            Optional<LocalDate> until = OccupiedTerritories.dataUntil(h.site(), iso.get(i));
            if (GnssConstants.INTERNATIONAL_SOURCE.containsKey(h.site())) {
                limited.put(h.site(), iso.get(i) + ": тимчасово окупована територія; дані використано повністю ("
                        + GnssConstants.INTERNATIONAL_SOURCE.get(h.site()) + ")");
            }
            if (until.isPresent()) {
                double mjdUntil = ChronoUnit.DAYS.between(LocalDate.of(1858, 11, 17), until.get());
                int cut = from;
                while (cut < to && s.mjd()[cut] < mjdUntil) {
                    cut++;
                }
                limited.put(h.site(), String.format(Locale.ROOT, "%s: дані до %s (тимчасово окупована територія, джерело не"
                        + " підтверджено; вилучено %d діб)", iso.get(i), until.get(), to - cut));
                to = cut;
            }
            int days = to - from;
            if (days < GnssConstants.MIN_YEARS * HarmonicFit.DAYS_PER_YEAR * 0.5) {
                rejected.put(h.site(), "мало діб після 2002 р.: " + days);
                continue;
            }
            double[] mjd = Arrays.copyOfRange(s.mjd(), from, to);
            double[] up = Arrays.copyOfRange(s.upMetres(), from, to);
            double[] sig = Arrays.copyOfRange(s.sigmaUpMetres(), from, to);
            List<LocalDate> st = steps.getOrDefault(h.site(), List.of()).stream().map(NglReader.Step::date).toList();
            StationSeries.Cleaned c;
            try {
                c = StationSeries.clean(h.site(), mjd, up, sig, st, T_REF);
            } catch (IllegalArgumentException | org.hipparchus.exception.MathRuntimeException e) {
                rejected.put(h.site(), "модель не оцінено: " + e.getMessage());
                continue;
            }
            StationSeries.Monthly m = StationSeries.monthly(mjd, c.upMm(), GnssConstants.MIN_DAYS_PER_MONTH);
            boolean ua = ukraine.stream().anyMatch(p -> p.contains(s.longitude(), s.latitude()));
            stations.add(new Station(h.site(), s.latitude(), s.longitude(), ua, basinOf(basins, s.longitude(),
                    s.latitude()), c, m, days));
        }
        System.out.printf(Locale.ROOT, "NGL %s: очищено %d станцій, відкинуто %d, не використано станцій країн %s: %d%n",
                ngl.getFileName(), stations.size(), rejected.size(), GnssConstants.EXCLUDED_COUNTRIES, excluded);
        assertTrue(excluded > 0, "станції країн-винятків мали бути в рамці");
        limited.forEach((k, v) -> System.out.println("Окупована територія: " + k + " " + v));

        double[] lat = stations.stream().mapToDouble(Station::lat).toArray();
        double[] lon = stations.stream().mapToDouble(Station::lon).toArray();
        LoveNumbers love = LoveNumbers.read(LoveNumbers.Set.LOADDEF2019, LOVE, NMAX_GAC)
                .inFrame(LoveNumbers.Frame.CF);

        // ---- 2. Прогноз GRACE: три центри × три фільтри; вісь — місяці CSR ----
        Map<String, CorrectedSeries.Series> centres = RawCorrectedSeries.build(RawCorrectedSeries.gia());
        List<YearMonth> axis = centres.get("CSR").months().stream().map(CorrectedSeries.Month::month).toList();
        double[] tAxis = centres.get("CSR").months().stream().mapToDouble(CorrectedSeries.Month::midYear).toArray();
        List<FilterChain> chains = List.of(FilterChain.ddk(DdkFilter.Level.DDK3, DDK_DIR),
                FilterChain.ddk(DdkFilter.Level.DDK2, DDK_DIR), FilterChain.gauss(300e3));
        // grace[фільтр][центр] → [станція][місяць осі]
        Map<String, Map<String, double[][]>> grace = new LinkedHashMap<>();
        for (FilterChain ch : chains) {
            Map<String, double[][]> byCentre = new LinkedHashMap<>();
            for (Map.Entry<String, CorrectedSeries.Series> e : centres.entrySet()) {
                CorrectedSeries.Series s = e.getValue();
                double[] w = LoadPrediction.weights(love, s.radius(), ch.degreeWeights(s.radius(), NMAX), NMAX,
                        FRAME);
                double[][] v = nanMatrix(stations.size(), axis.size());
                for (CorrectedSeries.Month m : s.months()) {
                    int k = axis.indexOf(m.month());
                    if (k < 0) {
                        continue;
                    }
                    double[] u = LoadPrediction.at(ch.apply(m.anomalies()), w, lat, lon);
                    for (int i = 0; i < u.length; i++) {
                        v[i][k] = u[i];
                    }
                }
                byCentre.put(e.getKey(), v);
            }
            byCentre.put("MEAN", meanOf(byCentre.values()));
            grace.put(ch.name(), byCentre);
        }
        String main = chains.get(0).name();
        // Той самий прогноз у системі CF — для порівняння.
        double[][] graceCm = predictionMean(centres, chains.get(0), love, LoveNumbers.Frame.CF, false, axis, lat, lon);
        // Прогноз у типовій системі без степеня 1: внесок степеня 1 (TN-13 і система відліку) у тренд.
        double[][] graceNo1 = predictionMean(centres, chains.get(0), love, FRAME, true, axis, lat, lon);

        // ---- 3. GAC: синтез до n = 180 без фільтра; кілька файлів на місяць — середнє ----
        double[][] gac = nanMatrix(stations.size(), axis.size());
        double[][] gacCm = nanMatrix(stations.size(), axis.size());
        int[][] gacCount = new int[stations.size()][axis.size()];
        int gacFiles = 0;
        for (String rel : List.of("RL06", "RL06.3")) {
            for (GsmFileName n : GsmCatalog.list(GAC.resolve(rel), GsmFileName.Kind.GAC, null, null)) {
                GsmFile f = GsmReader.read(n.path());
                YearMonth ym = YearMonth.from(DecimalYear.midpoint(f.start(), f.end()));
                int k = axis.indexOf(ym);
                if (k < 0) {
                    continue;
                }
                int nm = Math.min(NMAX_GAC, f.maxDegree());
                double[] u = LoadPrediction.at(f.coefficients(), LoadPrediction.weights(love, f.radius(), null, nm,
                        FRAME), lat, lon);
                double[] ucm = LoadPrediction.at(f.coefficients(), LoadPrediction.weights(love, f.radius(), null, nm,
                        LoveNumbers.Frame.CF), lat, lon);
                for (int i = 0; i < u.length; i++) {
                    gacCm[i][k] = gacCount[i][k] == 0 ? ucm[i] : gacCm[i][k] + ucm[i];
                    gac[i][k] = gacCount[i][k] == 0 ? u[i] : gac[i][k] + u[i];
                    gacCount[i][k]++;
                }
                gacFiles++;
            }
        }
        for (int i = 0; i < gac.length; i++) {
            for (int k = 0; k < axis.size(); k++) {
                gac[i][k] = gacCount[i][k] == 0 ? Double.NaN : gac[i][k] / gacCount[i][k];
                gacCm[i][k] = gacCount[i][k] == 0 ? Double.NaN : gacCm[i][k] / gacCount[i][k];
            }
        }
        System.out.printf(Locale.ROOT, "GAC: %d файлів%n", gacFiles);

        // ---- 4. Моделі суші (глобальні GLDAS): TWS → зміщення, n ≤ 60 без фільтра ----
        ModelLoading ml = new ModelLoading(love, centres.get("CSR").radius(), NMAX, FRAME);
        Map<String, double[][]> models = new LinkedHashMap<>();
        NetcdfGridReader.Region globe = new NetcdfGridReader.Region(-90, 90, -180, 180);
        for (LandModel lm : LandModel.values()) {
            Path dir = GLDAS.resolve(lm.name());
            if (!lm.isGlobal() || !Files.isDirectory(dir)) {
                continue;
            }
            double[][] v = nanMatrix(stations.size(), axis.size());
            for (Path f : lm.files(dir)) {
                for (LandModel.Month m : lm.read(f, globe)) {
                    int k = axis.indexOf(m.month());
                    if (k < 0) {
                        continue;
                    }
                    double[] u = ml.stations(m.components().tws(), m.grid(), lat, lon);
                    for (int i = 0; i < u.length; i++) {
                        v[i][k] = u[i];
                    }
                }
            }
            models.put(lm.name(), v);
        }
        if (!models.isEmpty()) {
            models.put("MEAN", meanOf(models.values()));
        }
        System.out.printf(Locale.ROOT, "Моделі суші: %s%n", models.keySet());

        // ---- 5. Порівняння на станціях ----
        List<Station> used = new ArrayList<>();
        List<Map<String, Comparison.Metrics>> metrics = new ArrayList<>();
        Map<String, double[][]> series = new HashMap<>();
        for (int i = 0; i < stations.size(); i++) {
            Station st = stations.get(i);
            double[] g = Comparison.aligned(st.monthly().months(), st.monthly().mm(), axis);
            double[] gc = new double[axis.size()];
            int n = 0;
            for (int k = 0; k < gc.length; k++) {
                gc[k] = g[k] - gac[i][k];
                if (!Double.isNaN(gc[k]) && !Double.isNaN(grace.get(main).get("MEAN")[i][k])) {
                    n++;
                }
            }
            if (n < GnssConstants.MIN_MONTHS) {
                rejected.put(st.site(), "спільних місяців з GRACE " + n);
                continue;
            }
            Map<String, Comparison.Metrics> mm = new LinkedHashMap<>();
            for (FilterChain ch : chains) {
                for (Map.Entry<String, double[][]> e : grace.get(ch.name()).entrySet()) {
                    if (ch.name().equals(main) || e.getKey().equals("MEAN")) {
                        mm.put("GRACE_" + ch.name() + "_" + e.getKey(),
                                Comparison.compare(axis, tAxis, gc, e.getValue()[i], T_REF));
                    }
                }
            }
            for (Map.Entry<String, double[][]> e : models.entrySet()) {
                mm.put("MODEL_" + e.getKey(), Comparison.compare(axis, tAxis, gc, e.getValue()[i], T_REF));
            }
            double[] gcm = new double[axis.size()];
            for (int k = 0; k < gcm.length; k++) {
                gcm[k] = g[k] - gacCm[i][k];
            }
            mm.put("GRACE_" + main + "_MEAN_CF", Comparison.compare(axis, tAxis, gcm, graceCm[i], T_REF));
            mm.put("GRACE_" + main + "_MEAN_NO1", Comparison.compare(axis, tAxis, gc, graceNo1[i], T_REF));
            mm.put("GAC", Comparison.compare(axis, tAxis, g, gac[i], T_REF));
            mm.put("GAC_CF", Comparison.compare(axis, tAxis, g, gacCm[i], T_REF));
            used.add(st);
            metrics.add(mm);
            double[][] out = {g, gac[i], gc, grace.get(main).get("MEAN")[i],
                models.containsKey("MEAN") ? models.get("MEAN")[i] : nanMatrix(1, axis.size())[0]};
            series.put(st.site(), out);
        }
        System.out.printf(Locale.ROOT, "Порівняно %d станцій (України — %d)%n", used.size(),
                used.stream().filter(Station::ukraine).count());
        assertTrue(used.size() >= 20, "замало станцій: " + used.size());

        String key = "GRACE_" + main + "_MEAN";
        writeStations(ngl, stations, used, rejected, limited);
        writeSeries(axis, tAxis, used, series);
        Map<String, Double> giaUp = giaUp(used);
        writeSummary(used, metrics, key, giaUp);
        Map<String, Predicate<Station>> groups = groups();
        writeRegions(used, metrics, groups, key, giaUp);

        // ---- 6. Правдоподібність ----
        double gacAmp = median(used, metrics, s -> true, m -> m.get("GAC").prediction().amplitude());
        double graceAmpUa = median(used, metrics, Station::ukraine, m -> m.get(key).prediction().amplitude());
        double gnssAmpUa = median(used, metrics, Station::ukraine, m -> m.get(key).gnss().amplitude());
        System.out.printf(Locale.ROOT, "Медіани річних амплітуд, мм: GAC %.2f; Україна — ГНСС−GAC %.2f, GRACE %.2f%n",
                gacAmp, gnssAmpUa, graceAmpUa);
        assertTrue(gacAmp > 0.3 && gacAmp < 5.0, "річна амплітуда GAC " + gacAmp);
        assertTrue(graceAmpUa > 1.0 && graceAmpUa < 8.0, "річна амплітуда прогнозу GRACE " + graceAmpUa);

        // ---- 7. Контроль Klos et al. (2026), сезонний складник ----
        klosControl(axis, tAxis, used, series);

        // ---- 8. Зіставлення з НУЛП і подія грудня 2019 р. ----
        nulp(used, metrics, key);
        december2019(axis, used, series);

        // ---- 9. Критерій Г1 (точні значення, не округлені з gnss_summary.txt) ----
        try (PrintWriter w = writer("gnss_g1.txt")) {
            w.printf(Locale.ROOT, "# Критерій Г1: %.1f ≤ A_прогн/A_ГНСС ≤ %.1f і |dphi| ≤ %.0f діб%n", G1_RATIO_MIN,
                    G1_RATIO_MAX, G1_PHASE_DAYS);
            w.println("# prediction group ok total");
            for (String k : metrics.get(0).keySet()) {
                if (k.startsWith("GAC")) {
                    continue;
                }
                for (Map.Entry<String, Predicate<Station>> gr : List.of(Map.entry("ukraine", groups.get("ukraine")),
                        Map.entry("all", (Predicate<Station>) s -> true))) {
                    int tot = 0;
                    int ok = 0;
                    for (int i = 0; i < used.size(); i++) {
                        if (!gr.getValue().test(used.get(i))) {
                            continue;
                        }
                        Comparison.Metrics m = metrics.get(i).get(k);
                        tot++;
                        if (m.amplitudeRatio() >= G1_RATIO_MIN && m.amplitudeRatio() <= G1_RATIO_MAX
                                && Math.abs(m.phaseDifferenceDays()) <= G1_PHASE_DAYS) {
                            ok++;
                        }
                    }
                    System.out.printf(Locale.ROOT, "Г1 %-24s %-8s: %d з %d станцій (%.0f %%)%n", k, gr.getKey(), ok, tot,
                            100.0 * ok / tot);
                    w.printf(Locale.ROOT, "%-24s %-8s %d %d%n", k, gr.getKey(), ok, tot);
                }
            }
        }
    }

    // ------------------------------------------------------------------ групи і вихід

    static Map<String, Predicate<Station>> groups() {
        Map<String, Predicate<Station>> g = new LinkedHashMap<>();
        g.put("ukraine", Station::ukraine);
        g.put("ukraine_west", s -> s.ukraine() && s.lon() < WEST_UKRAINE_MAX_LON);
        g.put("border", s -> !s.ukraine());
        g.put("all", s -> true);
        for (Basin b : Basin.values()) {
            g.put(b.code(), s -> b.code().equals(s.basin()));
        }
        return g;
    }

    static String basinOf(Basins basins, double lon, double lat) {
        if (basins == null) {
            return "-";
        }
        OptionalLong id = basins.polygonAt(lon, lat);
        if (id.isEmpty()) {
            return "-";
        }
        long outlet = basins.outlet(id.getAsLong());
        for (Basin b : Basin.values()) {
            if (b.outlet() == outlet) {
                return b.code();
            }
        }
        return "-";
    }

    static void writeStations(Path ngl, List<Station> all, List<Station> used, Map<String, String> rejected,
            Map<String, String> limited) throws IOException {
        try (PrintWriter w = writer("stations.txt")) {
            w.printf("# Станції NGL (%s), рамка %.0f–%.0f° пн. ш., %.0f–%.0f° сх. д.; добові розв'язки з %s%n",
                    ngl.getFileName(), LAT_S, LAT_N, LON_W, LON_E, FIRST_DAY);
            w.println("# site lat lon ukraine basin days steps outliers trend_mm_yr annual_mm used");
            for (Station s : all) {
                w.printf(Locale.ROOT, "%s %.4f %.4f %d %s %d %d %d %.2f %.2f %d%n", s.site(), s.lat(), s.lon(),
                        s.ukraine() ? 1 : 0, s.basin(), s.days(), s.c().stepEpochs().length, s.c().outliers(),
                        s.c().fit().trend(), s.c().fit().annual().amplitude(), used.contains(s) ? 1 : 0);
            }
            w.println("# Тимчасово окуповані території України (OccupiedTerritories):");
            limited.forEach((k, v) -> w.printf("# %s %s%n", k, v));
            w.println("# Відкинуті:");
            rejected.forEach((k, v) -> w.printf("# %s %s%n", k, v));
        }
    }

    static void writeSeries(List<YearMonth> axis, double[] t, List<Station> used, Map<String, double[][]> series)
            throws IOException {
        Path dir = OUT.resolve("series");
        Files.createDirectories(dir);
        for (Station s : used) {
            double[][] v = series.get(s.site());
            // Кожен ряд центровано на свої середні за спільні місяці (сталі на порівняння не впливають).
            boolean[] common = new boolean[axis.size()];
            for (int k = 0; k < axis.size(); k++) {
                common[k] = true;
                for (double[] x : v) {
                    common[k] &= !Double.isNaN(x[k]) || x == v[4];
                }
            }
            double[] mean = new double[v.length];
            for (int j = 0; j < v.length; j++) {
                mean[j] = meanWhere(v[j], common);
            }
            try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(dir.resolve("gnss_" + s.site() + ".txt"),
                    StandardCharsets.UTF_8))) {
                w.printf(Locale.ROOT, "# %s %.4f %.4f; мм, центровано на середні спільних місяців%n", s.site(), s.lat(),
                        s.lon());
                w.println("# year_decimal yyyy-mm gnss gac gnss_minus_gac grace_ddk3_mean model_mean");
                for (int k = 0; k < axis.size(); k++) {
                    w.printf(Locale.ROOT, "%.4f %s", t[k], axis.get(k));
                    for (int j = 0; j < v.length; j++) {
                        w.printf(Locale.ROOT, " %s", Double.isNaN(v[j][k]) ? "NaN" : String.format(Locale.ROOT,
                                "%.2f", v[j][k] - mean[j]));
                    }
                    w.println();
                }
            }
        }
    }

    static void writeSummary(List<Station> used, List<Map<String, Comparison.Metrics>> metrics, String key,
            Map<String, Double> giaUp)
            throws IOException {
        try (PrintWriter w = writer("gnss_summary.txt")) {
            w.println("# ГНСС (NGL, мінус GAC) проти прогнозів; A — річна амплітуда, мм; phi — доба максимуму;");
            w.println("# ratio = A_прогн/A_ГНСС; dphi = phi_ГНСС − phi_прогн, доби; ampred — зменшення річної амплітуди, %;");
            w.println("# wrmsred — зменшення WRMS без тренду, %; r_dt — кореляція без тренду; r_ds — без тренду і сезону;");
            w.println("# trend_gnss, trend_pred — лінійні тренди ГНСС − GAC і прогнозу, мм/рік (спільні місяці);");
            w.println("# gia_up — вертикальна швидкість GIA ICE-6G_D на станції, мм/рік (NaN — немає файлу)");
            w.printf("# site lat lon ua basin prediction n A_gnss phi_gnss A_pred phi_pred ratio dphi ampred wrmsred"
                    + " r_dt r_ds trend_gnss trend_pred gia_up%n");
            for (int i = 0; i < used.size(); i++) {
                Station s = used.get(i);
                for (Map.Entry<String, Comparison.Metrics> e : metrics.get(i).entrySet()) {
                    Comparison.Metrics m = e.getValue();
                    w.printf(Locale.ROOT, "%s %.4f %.4f %d %s %-22s %3d %5.2f %5.0f %5.2f %5.0f %5.2f %6.1f %6.1f %6.1f"
                            + " %5.2f %5.2f %6.2f %6.2f %6.2f%n", s.site(), s.lat(), s.lon(), s.ukraine() ? 1 : 0, s.basin(), e.getKey(),
                            m.months(), m.gnss().amplitude(), m.gnss().phaseDays(), m.prediction().amplitude(),
                            m.prediction().phaseDays(), m.amplitudeRatio(), m.phaseDifferenceDays(),
                            m.annualAmplitudeReductionPct(), m.wrmsReductionPct(), m.rDetrended(), m.rDeseasoned(),
                            m.gnssTrend(), m.predictionTrend(), giaUp.get(s.site()));
                }
            }
        }
    }

    static void writeRegions(List<Station> used, List<Map<String, Comparison.Metrics>> metrics,
            Map<String, Predicate<Station>> groups, String key, Map<String, Double> giaUp) throws IOException {
        try (PrintWriter w = writer("gnss_regions.txt")) {
            w.println("# Медіани за групами станцій; назви стовпців — як у gnss_summary.txt");
            w.println("# group prediction stations A_gnss A_pred ratio dphi ampred wrmsred r_dt r_ds"
                    + " trend_gnss trend_pred gia_up gnss-gia-pred");
            for (Map.Entry<String, Predicate<Station>> g : groups.entrySet()) {
                long cnt = used.stream().filter(g.getValue()).count();
                if (cnt == 0) {
                    continue;
                }
                for (String k : metrics.get(0).keySet()) {
                    Predicate<Station> p = g.getValue();
                    w.printf(Locale.ROOT, "%-18s %-22s %3d %5.2f %5.2f %5.2f %6.1f %6.1f %6.1f %5.2f %5.2f %6.2f %6.2f %6.2f %6.2f%n",
                            g.getKey(), k,
                            cnt, median(used, metrics, p, m -> m.get(k).gnss().amplitude()),
                            median(used, metrics, p, m -> m.get(k).prediction().amplitude()),
                            median(used, metrics, p, m -> m.get(k).amplitudeRatio()),
                            median(used, metrics, p, m -> m.get(k).phaseDifferenceDays()),
                            median(used, metrics, p, m -> m.get(k).annualAmplitudeReductionPct()),
                            median(used, metrics, p, m -> m.get(k).wrmsReductionPct()),
                            median(used, metrics, p, m -> m.get(k).rDetrended()),
                            median(used, metrics, p, m -> m.get(k).rDeseasoned()),
                            median(used, metrics, p, m -> m.get(k).gnssTrend()),
                            median(used, metrics, p, m -> m.get(k).predictionTrend()),
                            medianOf(used.stream().filter(p).mapToDouble(s -> giaUp.get(s.site())).toArray()),
                            medianOf(gnssMinusGiaMinusPred(used, metrics, p, k, giaUp)));
                }
            }
        }
    }

    /** Сезонний складник Klos et al. (2026) проти нашого ряду ГНСС − GAC без тренду, місяці до 2023 р. */
    static void klosControl(List<YearMonth> axis, double[] t, List<Station> used, Map<String, double[][]> series)
            throws IOException {
        if (!Files.isDirectory(KLOS)) {
            System.out.println("Klos: немає даних");
            return;
        }
        List<double[]> rows = new ArrayList<>();
        try (PrintWriter w = writer("klos_control.txt")) {
            w.println("# Контроль: сезонний складник Klos et al. (2026) проти ГНСС − GAC (без тренду), місяці ≤ 2023-12");
            w.println("# site months r A_ours A_klos phi_ours phi_klos");
            for (Station s : used) {
                Path f = KLOS.resolve(s.site() + " GPS benchmarks seasonal.txt");
                if (!Files.exists(f)) {
                    continue;
                }
                List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
                double[] mjd = new double[lines.size() - 1];
                double[] y = new double[lines.size() - 1];
                for (int i = 1; i < lines.size(); i++) {
                    String[] p = lines.get(i).trim().split("\\s+");
                    mjd[i - 1] = Double.parseDouble(p[0]);
                    y[i - 1] = Double.parseDouble(p[1]);
                }
                StationSeries.Monthly km = StationSeries.monthly(mjd, y, GnssConstants.MIN_DAYS_PER_MONTH);
                double[] k = Comparison.aligned(km.months(), km.mm(), axis);
                double[] ours = series.get(s.site())[2].clone();
                for (int i = 0; i < axis.size(); i++) {
                    if (axis.get(i).isAfter(KLOS_LAST) || Double.isNaN(k[i])) {
                        ours[i] = Double.NaN;
                    }
                    if (Double.isNaN(ours[i])) {
                        k[i] = Double.NaN;
                    }
                }
                double[] od = Seasonal.removeTrend(t, ours);
                Correlation.Result r;
                HarmonicFit.Result fo;
                HarmonicFit.Result fk;
                try {
                    r = Correlation.pearson(axis, od, k);
                    fo = HarmonicFit.fit(t, od, null, T_REF, true, new double[0]);
                    fk = HarmonicFit.fit(t, k, null, T_REF, true, new double[0]);
                } catch (IllegalArgumentException e) {
                    continue;
                }
                if (r.n() < GnssConstants.MIN_MONTHS) {
                    continue;
                }
                w.printf(Locale.ROOT, "%s %3d %5.2f %5.2f %5.2f %4.0f %4.0f%n", s.site(), r.n(), r.r(),
                        fo.annual().amplitude(), fk.annual().amplitude(), fo.annual().phaseDays(),
                        fk.annual().phaseDays());
                rows.add(new double[] {r.r(), fo.annual().amplitude() - fk.annual().amplitude(),
                    Comparison.wrapDays(fo.annual().phaseDays() - fk.annual().phaseDays())});
            }
        }
        if (rows.isEmpty()) {
            System.out.println("Klos: спільних станцій немає");
            return;
        }
        System.out.printf(Locale.ROOT, "Klos: %d спільних станцій; медіани: r %.2f, ΔA %.2f мм, Δφ %.0f діб%n",
                rows.size(), medianOf(rows.stream().mapToDouble(x -> x[0]).toArray()),
                medianOf(rows.stream().mapToDouble(x -> x[1]).toArray()),
                medianOf(rows.stream().mapToDouble(x -> x[2]).toArray()));
    }

    /** Показники станцій заходу України проти Forostyna et al. (2026). */
    static void nulp(List<Station> used, List<Map<String, Comparison.Metrics>> metrics, String key) {
        Predicate<Station> west = s -> s.ukraine() && s.lon() < WEST_UKRAINE_MAX_LON;
        List<String> sites = used.stream().filter(west).map(Station::site).toList();
        System.out.printf(Locale.ROOT, "НУЛП: станцій заходу України %d %s%n", sites.size(), sites);
        if (sites.isEmpty()) {
            return;
        }
        for (String k : List.of(key, "MODEL_MEAN")) {
            if (!metrics.get(0).containsKey(k)) {
                continue;
            }
            double[] amp = values(used, metrics, west, m -> m.get(k).gnss().amplitude());
            double[] red = values(used, metrics, west, m -> m.get(k).annualAmplitudeReductionPct());
            double[] wr = values(used, metrics, west, m -> m.get(k).wrmsReductionPct());
            double[] dp = values(used, metrics, west, m -> m.get(k).phaseDifferenceDays());
            long close = Arrays.stream(dp).filter(d -> Math.abs(d) < NULP_PHASE_DAYS).count();
            System.out.printf(Locale.ROOT, "НУЛП, %s: A_ГНСС %.1f–%.1f мм; зменшення амплітуди %.0f–%.0f %% (медіана %.0f;"
                    + " Forostyna: 41–86, теза 56,1); WRMS %.0f–%.0f %% (Forostyna RMS: 5–31); |Δφ| < 15 діб: %d з %d%n",
                    k, min(amp), max(amp), min(red), max(red), medianOf(red), min(wr), max(wr), close, dp.length);
        }
    }

    /** Відхилення грудня 2019 р. від сезонного ходу і тренду на станціях України: ГНСС, GAC, ГНСС − GAC. */
    static void december2019(List<YearMonth> axis, List<Station> used, Map<String, double[][]> series) {
        int k = axis.indexOf(DEC2019);
        if (k < 0) {
            return;
        }
        double[] t = new double[axis.size()];
        for (int i = 0; i < t.length; i++) {
            t[i] = axis.get(i).getYear() + (axis.get(i).getMonthValue() - 0.5) / 12.0;
        }
        List<double[]> rows = new ArrayList<>();
        for (Station s : used) {
            if (!s.ukraine()) {
                continue;
            }
            double[][] v = series.get(s.site());
            double[] row = new double[3];
            for (int j = 0; j < 3; j++) {
                row[j] = Seasonal.removeClimatology(axis, Seasonal.removeTrend(t, v[j]))[k];
            }
            if (!Double.isNaN(row[0])) {
                rows.add(row);
            }
        }
        System.out.printf(Locale.ROOT, "Грудень 2019, Україна (%d станцій), медіани відхилень, мм: ГНСС %.1f, GAC %.1f,"
                + " ГНСС − GAC %.1f%n", rows.size(), medianOf(rows.stream().mapToDouble(x -> x[0]).toArray()),
                medianOf(rows.stream().mapToDouble(x -> x[1]).toArray()),
                medianOf(rows.stream().mapToDouble(x -> x[2]).toArray()));
    }

    // ------------------------------------------------------------------ допоміжне

    /** Середній за центрами прогноз GRACE на станціях; dropDegree1 — без степеня 1. */
    static double[][] predictionMean(Map<String, CorrectedSeries.Series> centres, FilterChain ch, LoveNumbers love,
            LoveNumbers.Frame frame, boolean dropDegree1, List<YearMonth> axis, double[] lat, double[] lon) {
        List<double[][]> byCentre = new ArrayList<>();
        for (CorrectedSeries.Series s : centres.values()) {
            double[] w = LoadPrediction.weights(love, s.radius(), ch.degreeWeights(s.radius(), NMAX), NMAX, frame);
            if (dropDegree1) {
                w[1] = 0.0;
            }
            double[][] v = nanMatrix(lat.length, axis.size());
            for (CorrectedSeries.Month m : s.months()) {
                int k = axis.indexOf(m.month());
                if (k >= 0) {
                    double[] u = LoadPrediction.at(ch.apply(m.anomalies()), w, lat, lon);
                    for (int i = 0; i < u.length; i++) {
                        v[i][k] = u[i];
                    }
                }
            }
            byCentre.add(v);
        }
        return meanOf(byCentre);
    }

    /** Швидкість GIA ICE-6G_D у найближчому вузлі сітки 0,2°; NaN, якщо файлу немає. */
    static Map<String, Double> giaUp(List<Station> used) throws IOException {
        Map<String, Double> out = new HashMap<>();
        if (!Files.exists(GIA_UP)) {
            System.out.println("GIA ICE-6G_D: немає " + GIA_UP);
            used.forEach(s -> out.put(s.site(), Double.NaN));
            return out;
        }
        NetcdfGridReader.Region r = new NetcdfGridReader.Region(LAT_S - 1, LAT_N + 1, LON_W - 1, LON_E + 1);
        GridSeries g = NetcdfGridReader.read(GIA_UP, GIA_UP_VARIABLE, r);
        GeographicGrid grid = g.grid();
        double[][] f = g.values()[0];
        for (Station s : used) {
            int bi = 0;
            int bj = 0;
            for (int i = 0; i < grid.nlat(); i++) {
                if (Math.abs(grid.latitude(i) - s.lat()) < Math.abs(grid.latitude(bi) - s.lat())) {
                    bi = i;
                }
            }
            for (int j = 0; j < grid.nlon(); j++) {
                if (Math.abs(grid.longitude(j) - s.lon()) < Math.abs(grid.longitude(bj) - s.lon())) {
                    bj = j;
                }
            }
            out.put(s.site(), f[bi][bj]);
        }
        return out;
    }

    /** Тренд ГНСС − GAC без GIA мінус тренд прогнозу, мм/рік, для станцій групи. */
    static double[] gnssMinusGiaMinusPred(List<Station> used, List<Map<String, Comparison.Metrics>> metrics,
            Predicate<Station> p, String key, Map<String, Double> giaUp) {
        List<Double> v = new ArrayList<>();
        for (int i = 0; i < used.size(); i++) {
            Station s = used.get(i);
            if (p.test(s)) {
                Comparison.Metrics m = metrics.get(i).get(key);
                v.add(m.gnssTrend() - giaUp.get(s.site()) - m.predictionTrend());
            }
        }
        return v.stream().mapToDouble(Double::doubleValue).toArray();
    }

    static Path latestDir(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return null;
        }
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> Files.exists(p.resolve("DataHoldings.txt"))).max(Path::compareTo).orElse(null);
        }
    }

    static PrintWriter writer(String name) throws IOException {
        return new PrintWriter(Files.newBufferedWriter(OUT.resolve(name), StandardCharsets.UTF_8));
    }

    static double[][] nanMatrix(int n, int m) {
        double[][] v = new double[n][m];
        for (double[] r : v) {
            Arrays.fill(r, Double.NaN);
        }
        return v;
    }

    /** Поелементне середнє кількох матриць; NaN, якщо в будь-якій NaN (ансамбль — лише спільні місяці). */
    static double[][] meanOf(java.util.Collection<double[][]> xs) {
        List<double[][]> list = new ArrayList<>(xs);
        double[][] first = list.get(0);
        double[][] out = new double[first.length][first[0].length];
        for (int i = 0; i < first.length; i++) {
            for (int k = 0; k < first[0].length; k++) {
                double s = 0;
                for (double[][] x : list) {
                    s += x[i][k];
                }
                out[i][k] = s / list.size();
            }
        }
        return out;
    }

    static double meanWhere(double[] x, boolean[] mask) {
        double s = 0;
        int n = 0;
        for (int i = 0; i < x.length; i++) {
            if (mask[i] && !Double.isNaN(x[i])) {
                s += x[i];
                n++;
            }
        }
        return n == 0 ? 0.0 : s / n;
    }

    static double[] values(List<Station> used, List<Map<String, Comparison.Metrics>> metrics, Predicate<Station> p,
            java.util.function.ToDoubleFunction<Map<String, Comparison.Metrics>> f) {
        List<Double> v = new ArrayList<>();
        for (int i = 0; i < used.size(); i++) {
            if (p.test(used.get(i))) {
                v.add(f.applyAsDouble(metrics.get(i)));
            }
        }
        return v.stream().mapToDouble(Double::doubleValue).toArray();
    }

    static double median(List<Station> used, List<Map<String, Comparison.Metrics>> metrics, Predicate<Station> p,
            java.util.function.ToDoubleFunction<Map<String, Comparison.Metrics>> f) {
        return medianOf(values(used, metrics, p, f));
    }

    static double medianOf(double[] v) {
        double[] s = Arrays.stream(v).filter(x -> !Double.isNaN(x)).sorted().toArray();
        if (s.length == 0) {
            return Double.NaN;
        }
        return s.length % 2 == 1 ? s[s.length / 2] : 0.5 * (s[s.length / 2 - 1] + s[s.length / 2]);
    }

    static double min(double[] v) {
        return Arrays.stream(v).min().orElse(Double.NaN);
    }

    static double max(double[] v) {
        return Arrays.stream(v).max().orElse(Double.NaN);
    }
}
