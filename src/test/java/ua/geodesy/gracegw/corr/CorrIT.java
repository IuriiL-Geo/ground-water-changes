package ua.geodesy.gracegw.corr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.hipparchus.stat.correlation.PearsonsCorrelation;
import org.hipparchus.stat.regression.SimpleRegression;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.LoveNumbers.Frame;
import ua.geodesy.gracegw.corr.MasconGain.GainPolicy;
import ua.geodesy.gracegw.corr.MonthlySelection.OverlapPolicy;
import ua.geodesy.gracegw.io.GridSeries;
import ua.geodesy.gracegw.io.GsmCatalog;
import ua.geodesy.gracegw.io.GsmFile;
import ua.geodesy.gracegw.io.GsmFileName;
import ua.geodesy.gracegw.io.GsmReader;
import ua.geodesy.gracegw.io.LowDegreeRecord;
import ua.geodesy.gracegw.io.MasconReader;
import ua.geodesy.gracegw.io.NetcdfGridReader;
import ua.geodesy.gracegw.io.NetcdfGridReader.Region;
import ua.geodesy.gracegw.io.Tn13Reader;
import ua.geodesy.gracegw.io.Tn14Reader;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ua.geodesy.gracegw.sh.ShCoefficients;
import ua.geodesy.gracegw.sh.ShSynthesis;

/**
 * Поправки {@code corr} на всіх файлах GSM BA01 трьох центрів ({@code data/raw}). Звичайний
 * {@code ./mvnw test} цей клас не запускає; запуск: {@code ./mvnw test -Dtest=CorrIT}. Без даних тест
 * пропускається. Середні по регіону тут без фільтра (n ≤ 60): лише для відносних порівнянь — правила
 * чисел Лява, внеску GIA, узгодженості з масконами; остаточне порівняння — після модуля {@code filter}.
 */
class CorrIT {

    private static final Path RAW = Path.of("data/raw");
    private static final ReferencePeriod REF = new ReferencePeriod(2004.0, 2009.999);
    private static final Region UKRAINE = new Region(44, 53, 22, 41);
    private static final GeographicGrid GRID = GeographicGrid.regular(44, 53, 22, 41, 0.5);
    private static final String[][] CENTRES = {{"CSR", "UTCSR"}, {"JPL", "JPLEM"}, {"GFZ", "GFZOP"}};

    private static final Map<String, CorrectedSeries.Series> SERIES = new HashMap<>();
    private static GiaModel gia;

    private static Optional<Path> latest(Path dir, String glob) throws IOException {
        if (!Files.isDirectory(dir)) {
            return Optional.empty();
        }
        var m = dir.getFileSystem().getPathMatcher("glob:" + glob);
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(p -> m.matches(p.getFileName())).max(Comparator.naturalOrder());
        }
    }

    @BeforeAll
    static void build() throws IOException {
        Optional<Path> tn14 = latest(RAW.resolve("grace/TN"), "TN-14_*.txt");
        Optional<Path> giaFile = latest(RAW.resolve("gia"), "*ICE-6G_D*");
        assumeTrue(tn14.isPresent() && giaFile.isPresent(), "немає TN-14 або моделі GIA");
        List<LowDegreeRecord> r14 = Tn14Reader.read(tn14.get());
        gia = GiaModel.read(giaFile.get());
        for (String[] c : CENTRES) {
            Path tn13 = latest(RAW.resolve("grace/TN"), "TN-13_GEOC_" + c[0] + "_RL06.3.txt").orElseThrow();
            List<GsmFile> files = new ArrayList<>();
            for (String rel : List.of("RL06", "RL06.3")) {
                Path dir = RAW.resolve("grace/L2").resolve(c[0]).resolve(rel);
                assumeTrue(Files.isDirectory(dir), "немає " + dir);
                for (GsmFileName n : GsmCatalog.list(dir, c[1], "BA01")) {
                    files.add(GsmReader.read(n.path()));
                }
            }
            var ldr = new LowDegreeReplacement(r14, Tn13Reader.read(tn13), C30Policy.loomis2020());
            SERIES.put(c[0], CorrectedSeries.build(files, ldr, gia, REF, OverlapPolicy.LARGEST_OVERLAP));
        }
    }

    /** Середня EWH регіону з вагами площ, мм. */
    private static double regionalMean(ShCoefficients x, double[] weights) {
        double[][] v = ShSynthesis.grid(x, weights, GRID);
        double sum = 0;
        double area = 0;
        for (int i = 0; i < GRID.nlat(); i++) {
            for (int j = 0; j < GRID.nlon(); j++) {
                sum += GRID.cellArea(i, j) * v[i][j];
                area += GRID.cellArea(i, j);
            }
        }
        return sum / area;
    }

    private static double[] regionalSeries(CorrectedSeries.Series s, double[] weights) {
        return s.months().stream().mapToDouble(m -> regionalMean(m.anomalies(), weights)).toArray();
    }

    private static double[] years(CorrectedSeries.Series s) {
        return s.months().stream().mapToDouble(CorrectedSeries.Month::midYear).toArray();
    }

    private static double trend(double[] t, double[] y) {
        SimpleRegression r = new SimpleRegression();
        for (int k = 0; k < t.length; k++) {
            r.addData(t[k], y[k]);
        }
        return r.getSlope();
    }

    private static double[] ewhWeights(LoveNumbers.Set set, CorrectedSeries.Series s) throws IOException {
        LoveNumbers ln = LoveNumbers.read(set, LoveNumbersIT.file(set), 60).inFrame(Frame.CF);
        return LoadFactors.ewhMillimetres(ln, s.radius());
    }

    @Test
    void monthsAndLog() {
        for (String[] c : CENTRES) {
            CorrectedSeries.Series s = SERIES.get(c[0]);
            System.out.println(c[0] + ": місяців " + s.months().size() + ", перший " + s.months().get(0).month()
                    + ", останній " + s.months().get(s.months().size() - 1).month());
            s.log().forEach(l -> System.out.println("  " + l));
            // 262 розв'язки BA01; жовтень 2026 р. виключено (TN-13 ще не має запису).
            assertEquals(261, s.months().size(), c[0]);
            assertTrue(s.log().stream().anyMatch(l -> l.contains("TN-13") && l.contains("2026")), c[0]);
            assertTrue(s.log().stream().anyMatch(l -> l.contains("перенесено в порожній 2015-05")), c[0]);
            for (int k = 1; k < s.months().size(); k++) {
                assertTrue(s.months().get(k).month().isAfter(s.months().get(k - 1).month()), c[0]);
            }
            // Середнє аномалій за опорний період — нуль.
            double c20 = 0;
            int n = 0;
            for (CorrectedSeries.Month m : s.months()) {
                if (REF.contains(m.midYear())) {
                    c20 += m.anomalies().c(2, 0);
                    n++;
                }
            }
            assertEquals(0.0, c20 / n, 1e-18, c[0]);
        }
    }

    @Test
    void loveNumberSetsAndGia() throws IOException {
        CorrectedSeries.Series csr = SERIES.get("CSR");
        double[] t = years(csr);
        double[] ref = regionalSeries(csr, ewhWeights(LoveNumbers.Set.LOADDEF2019, csr));
        System.out.printf(Locale.ROOT, "CSR, регіон без фільтра (n ≤ 60), LoadDef: тренд %.2f мм/рік%n", trend(t, ref));
        for (LoveNumbers.Set set : LoveNumbers.Set.values()) {
            double[] y = regionalSeries(csr, ewhWeights(set, csr));
            double rms = 0;
            double max = 0;
            for (int k = 0; k < y.length; k++) {
                rms += (y[k] - ref[k]) * (y[k] - ref[k]);
                max = Math.max(max, Math.abs(y[k] - ref[k]));
            }
            rms = Math.sqrt(rms / y.length);
            System.out.printf(Locale.ROOT, "  %-13s тренд %.3f мм/рік; СКВ різниці з LoadDef %.3f мм, max %.3f мм%n",
                    set, trend(t, y), rms, max);
            assertTrue(rms < 1.0, set + ": " + rms);
        }
        // Внесок GIA над регіоном (віднятий тренд), мм/рік.
        for (LoveNumbers.Set set : LoveNumbers.Set.values()) {
            double[] w = ewhWeights(set, csr);
            double rate = regionalMean(gia.ratesFor(csr.gm(), csr.radius(), 60), w);
            System.out.printf(Locale.ROOT, "  GIA ICE-6G_D над регіоном (%s): %.3f мм/рік EWH%n", set, rate);
        }
    }

    @Test
    void centresAgreeWithJplMascons() throws IOException {
        Optional<Path> jpl = latest(RAW.resolve("mascons/JPL"), "GRCTellus.JPL.*.nc");
        assumeTrue(jpl.isPresent(), "немає масконів JPL");
        GridSeries masc = MasconReader.readEwh(jpl.get(), UKRAINE);
        Map<YearMonth, Double> mascMean = new HashMap<>();
        GeographicGrid g = masc.grid();
        for (int k = 0; k < masc.size(); k++) {
            double sum = 0;
            double area = 0;
            for (int i = 0; i < g.nlat(); i++) {
                for (int j = 0; j < g.nlon(); j++) {
                    sum += g.cellArea(i, j) * masc.values()[k][i][j];
                    area += g.cellArea(i, j);
                }
            }
            mascMean.put(YearMonth.from(masc.time()[k]), sum / area);
        }
        for (String[] c : CENTRES) {
            CorrectedSeries.Series s = SERIES.get(c[0]);
            double[] y = regionalSeries(s, ewhWeights(LoveNumbers.Set.LOADDEF2019, s));
            List<double[]> pairs = new ArrayList<>();
            for (int k = 0; k < y.length; k++) {
                Double m = mascMean.get(s.months().get(k).month());
                if (m != null) {
                    pairs.add(new double[] {y[k], m, s.months().get(k).midYear()});
                }
            }
            double[] a = pairs.stream().mapToDouble(p -> p[0]).toArray();
            double[] b = pairs.stream().mapToDouble(p -> p[1]).toArray();
            double[] tt = pairs.stream().mapToDouble(p -> p[2]).toArray();
            double r = new PearsonsCorrelation().correlation(a, b);
            System.out.printf(Locale.ROOT, "%s без фільтра ↔ маскони JPL: %d спільних місяців, r = %.3f; "
                    + "тренд %.2f і %.2f мм/рік%n", c[0], a.length, r, trend(tt, a), trend(tt, b));
            assertTrue(a.length >= 255, c[0]);
            assertTrue(r > 0.5, c[0] + ": r = " + r);
        }
    }

    /** Середнє з вагами площ для кожного шару ряду. */
    private static double[] areaMean(GridSeries s) {
        GeographicGrid g = s.grid();
        double[] out = new double[s.size()];
        for (int k = 0; k < s.size(); k++) {
            double sum = 0;
            double area = 0;
            for (int i = 0; i < g.nlat(); i++) {
                for (int j = 0; j < g.nlon(); j++) {
                    sum += g.cellArea(i, j) * s.values()[k][i][j];
                    area += g.cellArea(i, j);
                }
            }
            out[k] = sum / area;
        }
        return out;
    }

    @Test
    void jplGainPolicies() throws IOException {
        Optional<Path> jpl = latest(RAW.resolve("mascons/JPL"), "GRCTellus.JPL.*.nc");
        assumeTrue(jpl.isPresent(), "немає масконів JPL");
        GridSeries masc = MasconReader.readEwh(jpl.get(), UKRAINE);
        double[][] scale = NetcdfGridReader.read(jpl.get(), "scale_factor", UKRAINE).values()[0];
        double[][] land = NetcdfGridReader.read(jpl.get(), "land_mask", UKRAINE).values()[0];
        double[] t = new double[masc.size()];
        for (int k = 0; k < t.length; k++) {
            t[k] = masc.decimalYear(k);
        }
        double[] base = areaMean(masc);
        double sdBase = new org.hipparchus.stat.descriptive.moment.StandardDeviation().evaluate(base);
        System.out.println("Маскони JPL над регіоном, правила коефіцієнтів підсилення:");
        for (GainPolicy p : GainPolicy.values()) {
            MasconGain.Result r = MasconGain.apply(masc, scale, land, p);
            double[] y = areaMean(r.series());
            double sd = new org.hipparchus.stat.descriptive.moment.StandardDeviation().evaluate(y);
            System.out.printf(Locale.ROOT, "  %-17s клітинок %3d (від'ємних на суходолі %d): тренд %.2f мм/рік, "
                    + "СКВ ряду %.1f мм (×%.3f), r з NONE %.4f%n", p, r.changedCells(), r.negativeCells(),
                    trend(t, y), sd, sd / sdBase, new PearsonsCorrelation().correlation(base, y));
            if (p != GainPolicy.NONE) {
                assertEquals(15, r.negativeCells());
            }
        }
    }
}
