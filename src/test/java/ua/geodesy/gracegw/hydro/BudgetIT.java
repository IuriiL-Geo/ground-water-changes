package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static ua.geodesy.gracegw.hydro.HydroIT.DDK_DIR;
import static ua.geodesy.gracegw.hydro.HydroIT.GRID;
import static ua.geodesy.gracegw.hydro.HydroIT.NMAX;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.CorrectedSeries;
import ua.geodesy.gracegw.corr.LoveNumbers;
import ua.geodesy.gracegw.corr.RawCorrectedSeries;
import ua.geodesy.gracegw.filter.DdkFilter;
import ua.geodesy.gracegw.filter.FilterChain;
import ua.geodesy.gracegw.io.GridSeries;
import ua.geodesy.gracegw.io.MasconReader;
import ua.geodesy.gracegw.sh.ShSynthesis;
import ua.geodesy.gracegw.stats.TrendFit;

/**
 * Бюджет похибок трендів GWSA і k·TWSA (план, розд. 5) і перевірка гіпотези Г3.
 * <p>
 * Вхід — ряди, які записують {@code HydroIT} і {@code SurfaceWaterIT} у {@code data/processed/hydro}
 * (спершу запустити їх), а також GIA, числа Лява і маскони CSR з {@code data/raw}. Головна оцінка GWSA —
 * з відніманням SWS шляхом GRACE: k·(TWSA − SWS_f) − SM − SWE − CWS (DDK3, ансамбль 3 центри × 4 моделі).
 * Складники — {@link TrendBudget.Component}. Вихід — {@code data/processed/budget/}.
 */
class BudgetIT {

    static final Path HYDRO = HydroIT.OUT;
    static final Path OUT = Path.of("data/processed/budget");

    /** Періоди: увесь ряд і період Solovey et al. (2024): 2012–2023 рр. включно. */
    private static final String[] PERIOD_LABEL = {"2002-2026", "2012-2023"};
    private static final double[][] PERIOD = {{Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY}, {2012.0, 2024.0}};
    private static final int FULL = 0;
    private static final int G3 = 1;

    private static final List<String> CENTRES = List.of("CSR", "JPL", "GFZ");
    private static final String MAIN_FILTER = "DDK3";

    /**
     * Г3 (план, розд. 2): тренд TWS басейну Західного Бугу за 2012–2023 рр. −8,8 ± 5,2 мм/рік (Solovey et al.,
     * 2024, Meteorology. Hydrology. Environmental Monitoring 2024(6), 4–16, анотація; маскони CSR RL06.3, модель
     * «тренд + річна + піврічна», їхнє рівн. 5; зміст «±» у статті не вказано).
     */
    private static final double G3_TREND = -8.8;
    private static final double G3_HALF_WIDTH = 5.2;
    /** Пункт (в) Г3: частка тренду GWSA у тренді k·TWSA, з якої зниження вважаємо «значною мірою» підземним. */
    private static final double G3_GROUNDWATER_SHARE = 0.5;
    /** Регіони Г3. */
    private static final String WESTERN_BUG = Basin.WESTERN_BUG.code();
    private static final List<String> G3_SPREAD = List.of(StudyRegions.CENTRAL, StudyRegions.SOUTH);

    /** Текстова таблиця: імена стовпців з останнього рядка-коментаря і значення. */
    record Table(Map<String, double[]> columns) {

        double[] get(String name) {
            double[] v = columns.get(name);
            if (v == null) {
                throw new IllegalArgumentException("немає стовпця " + name + " серед " + columns.keySet());
            }
            return v;
        }

        static Table read(Path file) throws IOException {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            String[] names = null;
            List<double[]> rows = new ArrayList<>();
            for (String l : lines) {
                if (l.startsWith("#")) {
                    names = l.substring(1).trim().split("\\s+");
                    continue;
                }
                if (l.isBlank()) {
                    continue;
                }
                String[] f = l.trim().split("\\s+");
                double[] r = new double[f.length];
                for (int i = 0; i < f.length; i++) {
                    r[i] = Double.parseDouble(f[i]);
                }
                rows.add(r);
            }
            Map<String, double[]> cols = new LinkedHashMap<>();
            for (int c = 0; c < names.length; c++) {
                double[] v = new double[rows.size()];
                for (int k = 0; k < v.length; k++) {
                    v[k] = rows.get(k)[c];
                }
                cols.put(names[c], v);
            }
            return new Table(cols);
        }
    }

    /** Середнє масивів по елементах (NaN, якщо хоч в одному NaN). */
    private static double[] mean(List<double[]> xs) {
        double[] m = new double[xs.get(0).length];
        for (double[] x : xs) {
            for (int k = 0; k < m.length; k++) {
                m[k] += x[k] / xs.size();
            }
        }
        return m;
    }

    private static double trend(double[] t, double[] y, int period) {
        return TrendFit.fit(t, y, PERIOD[period][0], PERIOD[period][1]).trend();
    }

    /** Дані одного регіону з файлів HydroIT і SurfaceWaterIT. */
    record Region(String name, Table sws, Table ddk3, Map<String, Table> filters, double k, double kSigma,
            Map<String, Table> leakage, List<String> models) {
    }

    private static Region region(String name, Map<String, Double> k, Map<String, Double> kSigma,
            List<String> filterNames, List<String> gldas) throws IOException {
        Table sws = Table.read(HYDRO.resolve("gwsa_sws_" + name + ".txt"));
        Table ddk3 = Table.read(HYDRO.resolve("gwsa_" + name + ".txt"));
        Map<String, Table> filters = new LinkedHashMap<>();
        filters.put(MAIN_FILTER, ddk3);
        for (String f : filterNames) {
            filters.put(f, Table.read(HYDRO.resolve("filters").resolve("gwsa_" + f + "_" + name + ".txt")));
        }
        Map<String, Table> leak = new LinkedHashMap<>();
        for (String m : gldas) {
            leak.put(m, Table.read(HYDRO.resolve("gain_series_" + MAIN_FILTER + "_" + m + ".txt")));
        }
        List<String> models = new ArrayList<>();
        for (String c : ddk3.columns().keySet()) {
            if (c.startsWith(CENTRES.get(0) + "_")) {
                models.add(c.substring(CENTRES.get(0).length() + 1));
            }
        }
        return new Region(name, sws, ddk3, filters, k.get(name), kSigma.get(name), leak, models);
    }

    /** Члени ансамблю центр_модель з таблиці. */
    private static double[] member(Table tb, String centre, String model) {
        return tb.get(centre + "_" + model);
    }

    /** Похибки, спільні для GWSA і k·TWSA: k, витік, GIA, числа Лява. */
    private static void common(Map<TrendBudget.Component, Double> c, Region r, double[] t, int p, double trendKTwsa,
            double giaRate, Map<LoveNumbers.Set, double[]> loveTwsa, double[] loveT) {
        // k: відносне СКВ k за моделями GLDAS переходить у тренд k·TWSA.
        c.put(TrendBudget.Component.GAIN, r.kSigma() / r.k() * Math.abs(trendKTwsa));
        // Залишковий витік (Landerer & Swenson, 2012, рівн. 1 і табл. 1): тренд y − k̄·x за кожною моделлю GLDAS,
        // СКВ відносно нуля за моделями (містить і зміщення).
        double s2 = 0;
        for (Table lt : r.leakage().values()) {
            double[] y = lt.get("y_" + r.name());
            double[] x = lt.get("x_" + r.name());
            double[] res = new double[y.length];
            for (int i = 0; i < y.length; i++) {
                res[i] = y[i] - r.k() * x[i];
            }
            double tr = trend(lt.get("decimal_year"), res, p);
            s2 += tr * tr / r.leakage().size();
        }
        c.put(TrendBudget.Component.LEAKAGE, Math.sqrt(s2));
        // GIA: уся величина віднятого тренду над регіоном, після фільтра і множення на k.
        c.put(TrendBudget.Component.GIA, Math.abs(r.k() * giaRate));
        // Числа Лява: СКВ трендів k·TWSA CSR за трьома наборами.
        double[] tr = loveTwsa.values().stream().mapToDouble(y -> r.k() * trend(loveT, y, p)).toArray();
        c.put(TrendBudget.Component.LOVE, TrendBudget.std(tr));
    }

    record Line(String quantity, String region, TrendBudget budget, TrendFit.Result fit) {
    }

    @Test
    void trendBudgetAndHypothesisG3() throws IOException {
        Path gain = HYDRO.resolve("gain_" + MAIN_FILTER + ".txt");
        assumeTrue(Files.exists(gain) && Files.exists(HYDRO.resolve("gwsa_sws_summary.txt"))
                && Files.isDirectory(HYDRO.resolve("filters")) && Files.isDirectory(DDK_DIR),
                "спершу HydroIT і SurfaceWaterIT");

        // ---- k за моделями GLDAS ----
        List<String> gainLines = Files.readAllLines(gain, StandardCharsets.UTF_8);
        String[] head = gainLines.get(1).substring(1).trim().split("\\s+");
        List<String> gldas = new ArrayList<>(List.of(head).subList(1, head.length - 2));
        Map<String, Double> k = new LinkedHashMap<>();
        Map<String, Double> kSigma = new LinkedHashMap<>();
        for (String l : gainLines) {
            if (l.startsWith("#")) {
                continue;
            }
            String[] f = l.trim().split("\\s+");
            double[] v = new double[gldas.size()];
            for (int i = 0; i < v.length; i++) {
                v[i] = Double.parseDouble(f[1 + i]);
            }
            k.put(f[0], Double.parseDouble(f[1 + gldas.size()]));
            kSigma.put(f[0], TrendBudget.std(v));
        }
        List<String> filterNames = new ArrayList<>();
        try (var s = Files.list(HYDRO.resolve("filters"))) {
            s.map(x -> x.getFileName().toString()).filter(n -> n.endsWith("_" + StudyRegions.UKRAINE + ".txt"))
                    .map(n -> n.substring("gwsa_".length(), n.length() - ("_" + StudyRegions.UKRAINE + ".txt").length()))
                    .sorted().forEach(filterNames::add);
        }
        List<String> regions = new ArrayList<>();
        for (String r : k.keySet()) {
            if (Files.exists(HYDRO.resolve("gwsa_sws_" + r + ".txt"))) {
                regions.add(r);
            }
        }
        assertTrue(regions.containsAll(List.of(StudyRegions.UKRAINE, WESTERN_BUG)), "регіони: " + regions);

        // ---- GIA і числа Лява (CSR, DDK3) ----
        Map<String, RegionMask> masks05 = HydroIT.masksOn(GRID);
        FilterChain chain = FilterChain.ddk(DdkFilter.Level.DDK3, DDK_DIR);
        CorrectedSeries.Series csr = HydroIT.csr();
        double[] ewh = RawCorrectedSeries.ewhWeights(LoveNumbers.Set.LOADDEF2019, csr.radius(), NMAX);
        double[] beta = chain.degreeWeights(csr.radius(), NMAX);
        double[] w = new double[NMAX + 1];
        for (int n = 0; n <= NMAX; n++) {
            w[n] = ewh[n] * beta[n];
        }
        double[][] giaField = ShSynthesis.grid(
                chain.apply(RawCorrectedSeries.gia().ratesFor(csr.gm(), csr.radius(), NMAX)), w, GRID);
        Map<LoveNumbers.Set, HydroIT.Grace> love = new EnumMap<>(LoveNumbers.Set.class);
        for (LoveNumbers.Set set : LoveNumbers.Set.values()) {
            love.put(set, HydroIT.grace(csr, chain, masks05, set));
        }
        double[] loveT = love.values().iterator().next().years();

        // ---- Бюджети ----
        Files.createDirectories(OUT);
        Map<String, Map<String, Line>> lines = new LinkedHashMap<>();   // період → (величина/регіон) → рядок
        Map<String, Region> data = new LinkedHashMap<>();
        for (String name : regions) {
            data.put(name, region(name, k, kSigma, filterNames, gldas));
        }
        for (int p = 0; p < PERIOD.length; p++) {
            final int pp = p;
            Map<String, Line> out = new LinkedHashMap<>();
            for (Region r : data.values()) {
                double[] t = r.sws().get("decimal_year");
                double giaRate = masks05.get(r.name()).mean(giaField);
                Map<LoveNumbers.Set, double[]> loveTwsa = new EnumMap<>(LoveNumbers.Set.class);
                love.forEach((set, g) -> loveTwsa.put(set, g.series().get(r.name())));
                double[] kTwsa = r.ddk3().get("kTWSA");
                double trendKTwsa = trend(r.ddk3().get("decimal_year"), kTwsa, p);

                // Розкид за центрами: середнє членів центру за моделями (однаковий для GWSA і k·TWSA, бо
                // середнє моделей суші віднімається від усіх центрів).
                double[] byCentre = CENTRES.stream().mapToDouble(c -> trend(t,
                        mean(r.models().stream().map(m -> member(r.sws(), c, m)).toList()), pp)).toArray();
                double[] byModel = r.models().stream().mapToDouble(m -> trend(t,
                        mean(CENTRES.stream().map(c -> member(r.sws(), c, m)).toList()), pp)).toArray();

                // GWSA з SWS_f
                TrendFit.Result fit = TrendFit.fit(t, r.sws().get("mean"), PERIOD[p][0], PERIOD[p][1]);
                Map<TrendBudget.Component, Double> c = new EnumMap<>(TrendBudget.Component.class);
                c.put(TrendBudget.Component.STATISTICAL, fit.sigma());
                c.put(TrendBudget.Component.CENTRES, TrendBudget.std(byCentre));
                c.put(TrendBudget.Component.LAND_MODELS, TrendBudget.std(byModel));
                c.put(TrendBudget.Component.FILTER, TrendBudget.std(r.filters().values().stream()
                        .mapToDouble(tb -> trend(tb.get("decimal_year"), tb.get("mean"), pp)).toArray()));
                common(c, r, t, p, trendKTwsa, giaRate, loveTwsa, loveT);
                // SWS: GWSA_d = GWSA_f + k·SWS_f − SWS_d (пряме віднімання замість шляху GRACE).
                double[] f = r.sws().get("mean");
                double[] swsF = r.sws().get("SWS_f");
                double[] swsD = r.sws().get("SWS_d");
                double[] d = new double[f.length];
                for (int i = 0; i < f.length; i++) {
                    d[i] = f[i] + r.k() * swsF[i] - swsD[i];
                }
                c.put(TrendBudget.Component.SURFACE_WATER, Math.abs(fit.trend() - trend(t, d, p)));
                out.put("GWSA/" + r.name(), new Line("GWSA", r.name(), new TrendBudget(fit.trend(), c), fit));

                // k·TWSA (без моделей суші і SWS: величина повна)
                TrendFit.Result fitT = TrendFit.fit(r.ddk3().get("decimal_year"), kTwsa, PERIOD[p][0], PERIOD[p][1]);
                Map<TrendBudget.Component, Double> ct = new EnumMap<>(TrendBudget.Component.class);
                ct.put(TrendBudget.Component.STATISTICAL, fitT.sigma());
                ct.put(TrendBudget.Component.CENTRES, TrendBudget.std(byCentre));
                ct.put(TrendBudget.Component.FILTER, TrendBudget.std(r.filters().values().stream()
                        .mapToDouble(tb -> trend(tb.get("decimal_year"), tb.get("kTWSA"), pp)).toArray()));
                common(ct, r, t, p, trendKTwsa, giaRate, loveTwsa, loveT);
                out.put("kTWSA/" + r.name(), new Line("kTWSA", r.name(), new TrendBudget(fitT.trend(), ct), fitT));
            }
            lines.put(PERIOD_LABEL[p], out);
            writeBudget(OUT.resolve("budget_" + PERIOD_LABEL[p] + ".txt"), PERIOD_LABEL[p], out);
        }

        // ---- Контроль: тренд України збігається з gwsa_sws_summary (тренд_f, DDK3) ----
        Line ua = lines.get(PERIOD_LABEL[FULL]).get("GWSA/" + StudyRegions.UKRAINE);
        double summaryF = Double.NaN;
        for (String l : Files.readAllLines(HYDRO.resolve("gwsa_sws_summary.txt"), StandardCharsets.UTF_8)) {
            String[] fl = l.trim().split("\\s+");
            if (fl.length > 4 && fl[0].equals(MAIN_FILTER) && fl[1].equals(StudyRegions.UKRAINE)) {
                summaryF = Double.parseDouble(fl[4]);
            }
        }
        System.out.printf(Locale.ROOT, "GWSA України 2002–2026: %.2f ± %.2f мм/рік (σ_AR %.2f, ρ₁ %.2f, n_eff %.0f)%n",
                ua.budget().trend(), ua.budget().total(), ua.fit().sigma(), ua.fit().rho1(), ua.fit().nEff());
        assertEquals(summaryF, ua.budget().trend(), 0.01, "тренд України проти gwsa_sws_summary");
        assertTrue(ua.budget().total() > ua.fit().sigma());
        assertTrue(ua.budget().significant(), "тренд України має бути значущим");

        g3(lines, data);
    }

    private static void writeBudget(Path file, String label, Map<String, Line> out) throws IOException {
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(file, StandardCharsets.UTF_8))) {
            w.printf(Locale.ROOT, "# Бюджет похибок трендів, мм/рік, період %s; GWSA = k·(TWSA − SWS_f) − SM − SWE − CWS, "
                    + "kTWSA = k·TWSA; DDK3, 3 центри × 4 моделі; σ = √Σσᵢ² (складники незалежні); 95 %% = 1,96σ%n", label);
            w.print("# величина регіон тренд");
            for (TrendBudget.Component c : TrendBudget.Component.values()) {
                w.print(" s_" + c.name());
            }
            w.println(" s_сума пів95 значущий rho1 n_eff n");
            for (Line l : out.values()) {
                TrendBudget b = l.budget();
                w.printf(Locale.ROOT, "%-6s %-22s %7.2f", l.quantity(), l.region(), b.trend());
                for (TrendBudget.Component c : TrendBudget.Component.values()) {
                    w.printf(Locale.ROOT, " %5.2f", b.sigma(c));
                }
                w.printf(Locale.ROOT, " %5.2f %5.2f %d %5.2f %5.1f %3d%n", b.total(), b.halfWidth95(),
                        b.significant() ? 1 : 0, l.fit().rho1(), l.fit().nEff(), l.fit().n());
            }
        }
    }

    /** Г3: пункти (а) відтворення, (б) поширення, (в) частка підземних вод. */
    private static void g3(Map<String, Map<String, Line>> lines, Map<String, Region> data) throws IOException {
        Map<String, Line> g3 = lines.get(PERIOD_LABEL[G3]);
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve("g3.txt"), StandardCharsets.UTF_8))) {
            w.printf(Locale.ROOT, "# Гіпотеза Г3: тренд TWS Західного Бугу 2012–2023 %.1f ± %.1f мм/рік (Solovey et al., 2024; "
                    + "маскони CSR RL06.3); поширення на центр і південь; частка підземних вод%n", G3_TREND, G3_HALF_WIDTH);

            // (а) Відтворення: маскони CSR тією самою моделлю і наш k·TWSA.
            w.println("# (а) джерело тренд σ_AR ρ1 n");
            Optional<Path> mascon = RawCorrectedSeries.latest(RawCorrectedSeries.RAW.resolve("mascons/CSR"),
                    "CSR_GRACE_GRACE-FO_RL0603_Mascons_all-corrections.nc");
            TrendFit.Result csrMascon = null;
            if (mascon.isPresent()) {
                GridSeries m = MasconReader.readEwh(mascon.get(), HydroIT.REGION);
                RegionMask mask = HydroIT.masksOn(m.grid()).get(WESTERN_BUG);
                double[] t = new double[m.size()];
                double[] y = new double[m.size()];
                for (int i = 0; i < t.length; i++) {
                    t[i] = m.decimalYear(i);
                    y[i] = mask.mean(m.values()[i]);
                }
                csrMascon = TrendFit.fit(t, y, PERIOD[G3][0], PERIOD[G3][1]);
                w.printf(Locale.ROOT, "маскони_CSR %7.2f %5.2f %5.2f %3d%n", csrMascon.trend(), csrMascon.sigma(),
                        csrMascon.rho1(), csrMascon.n());
            }
            Region wb = data.get(WESTERN_BUG);
            Line kt = g3.get("kTWSA/" + WESTERN_BUG);
            TrendFit.Result raw = TrendFit.fit(wb.ddk3().get("decimal_year"),
                    java.util.Arrays.stream(wb.ddk3().get("kTWSA")).map(v -> v / wb.k()).toArray(),
                    PERIOD[G3][0], PERIOD[G3][1]);
            w.printf(Locale.ROOT, "TWSA_DDK3 %7.2f %5.2f %5.2f %3d%n", raw.trend(), raw.sigma(), raw.rho1(), raw.n());
            w.printf(Locale.ROOT, "kTWSA_DDK3 %7.2f %5.2f %5.2f %3d  σ_сума %.2f%n", kt.fit().trend(), kt.fit().sigma(),
                    kt.fit().rho1(), kt.fit().n(), kt.budget().total());
            boolean a = Math.abs(kt.budget().trend() - G3_TREND) <= G3_HALF_WIDTH
                    && kt.budget().trend() + 2 * kt.fit().sigma() < 0;
            w.printf(Locale.ROOT, "(а) |kTWSA − (%.1f)| ≤ %.1f і kTWSA + 2σ_AR < 0: %s%n", G3_TREND, G3_HALF_WIDTH,
                    a ? "так" : "ні");

            // (б) Поширення: тренди k·TWSA і GWSA центру і півдня від'ємні й значущі в обох періодах.
            w.println("# (б) період величина регіон тренд σ_сума значущий");
            boolean b = true;
            for (int p = 0; p < PERIOD.length; p++) {
                for (String reg : new String[] {StudyRegions.CENTRAL, StudyRegions.SOUTH, StudyRegions.SOUTH_CRIMEA,
                    WESTERN_BUG, StudyRegions.UKRAINE}) {
                    for (String q : new String[] {"kTWSA", "GWSA"}) {
                        Line l = lines.get(PERIOD_LABEL[p]).get(q + "/" + reg);
                        if (l == null) {
                            continue;
                        }
                        boolean ok = l.budget().trend() < 0 && l.budget().significant();
                        if (G3_SPREAD.contains(reg)) {
                            b &= ok;
                        }
                        w.printf(Locale.ROOT, "%s %-5s %-14s %7.2f %5.2f %d%n", PERIOD_LABEL[p], q, reg,
                                l.budget().trend(), l.budget().total(), ok ? 1 : 0);
                    }
                }
            }
            b &= G3_SPREAD.stream().allMatch(r -> lines.get(PERIOD_LABEL[G3]).containsKey("GWSA/" + r));
            w.printf(Locale.ROOT, "(б) центр і південь: від'ємні й значущі в обох періодах: %s%n", b ? "так" : "ні");

            // (в) Частка GWSA (без SWS) у тренді k·TWSA для кожної моделі суші: 1 − тренд(Sₘ)/тренд(k·TWSA),
            // Sₘ = k·TWSA − середнє за центрами членів моделі m. Пункт виконано, якщо найменша частка ≥ 0,5.
            w.println("# (в) період регіон частка_GWSA_SWSf частка_мін_за_моделями частка_макс");
            boolean c = true;
            for (int p = 0; p < PERIOD.length; p++) {
                for (String reg : new String[] {WESTERN_BUG, StudyRegions.CENTRAL, StudyRegions.SOUTH,
                    StudyRegions.UKRAINE}) {
                    Region r = data.get(reg);
                    if (r == null) {
                        continue;
                    }
                    double[] t = r.ddk3().get("decimal_year");
                    double[] kTwsa = r.ddk3().get("kTWSA");
                    double tk = trend(t, kTwsa, p);
                    double min = Double.POSITIVE_INFINITY;
                    double max = Double.NEGATIVE_INFINITY;
                    for (String m : r.models()) {
                        double[] g = mean(CENTRES.stream().map(cn -> member(r.ddk3(), cn, m)).toList());
                        double[] s = new double[g.length];
                        for (int i = 0; i < s.length; i++) {
                            s[i] = kTwsa[i] - g[i];
                        }
                        double share = 1 - trend(t, s, p) / tk;
                        min = Math.min(min, share);
                        max = Math.max(max, share);
                    }
                    double main = lines.get(PERIOD_LABEL[p]).get("GWSA/" + reg).budget().trend() / tk;
                    boolean counts = reg.equals(WESTERN_BUG) ? p == G3 : G3_SPREAD.contains(reg);
                    if (counts) {
                        c &= min >= G3_GROUNDWATER_SHARE;
                    }
                    w.printf(Locale.ROOT, "%s %-14s %5.2f %5.2f %5.2f%n", PERIOD_LABEL[p], reg, main, min, max);
                }
            }
            w.printf(Locale.ROOT, "(в) частка підземних вод ≥ %.1f для всіх моделей суші (Зх. Буг 2012–2023, центр і "
                    + "південь в обох періодах): %s%n", G3_GROUNDWATER_SHARE, c ? "так" : "ні");
            String verdict = a && b && c ? "підтверджено" : (a || b || c ? "частково підтверджено" : "не підтверджено");
            w.printf(Locale.ROOT, "Вердикт Г3: %s%n", verdict);
            System.out.printf(Locale.ROOT, "Г3: (а) %s, (б) %s, (в) %s → %s; Зх. Буг 2012–2023: k·TWSA %.2f ± %.2f "
                    + "(σ_AR %.2f), маскони CSR %s%n", a, b, c, verdict, kt.budget().trend(), kt.budget().total(),
                    kt.fit().sigma(), csrMascon == null ? "—" : String.format(Locale.ROOT, "%.2f ± %.2f",
                            csrMascon.trend(), csrMascon.sigma()));
        }
    }
}
