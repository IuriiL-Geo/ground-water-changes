package ua.geodesy.gracegw.filter;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.hipparchus.stat.correlation.PearsonsCorrelation;
import org.hipparchus.stat.regression.OLSMultipleLinearRegression;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.corr.CorrectedSeries;
import ua.geodesy.gracegw.corr.LoveNumbers;
import ua.geodesy.gracegw.corr.RawCorrectedSeries;
import ua.geodesy.gracegw.io.GridSeries;
import ua.geodesy.gracegw.io.MasconReader;
import ua.geodesy.gracegw.io.NetcdfGridReader.Region;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ua.geodesy.gracegw.sh.ShSynthesis;

/**
 * Порівняння варіантів фільтрації з масконами JPL RL06.3Mv04 CRI і CSR RL06.3 над прямокутником України
 * (44–53° пн. ш., 22–41° сх. д.) для BA01 трьох центрів (n ≤ 60, LoadDef CF, усі поправки {@code corr}).
 * Запуск: {@code ./mvnw test -Dtest=FilterIT}; без даних тест пропускається. Таблицю записує в
 * {@code data/processed/filter/filter_compare.txt}.
 *
 * <p>Показники: (1) середнє по регіону з вагами площ — кореляція r, СКВ різниці (після вирівнювання середніх
 * на спільних місяцях), тренд, річна амплітуда (МНК: a + b·t + c·cos 2πt + d·sin 2πt); (2) за клітинками
 * 0,5° сітки JPL — середня за клітинками кореляція і середня СКВ різниці (чутлива до смуг і витікання).
 */
class FilterIT {

    private static final Region UKRAINE = new Region(44, 53, 22, 41);
    private static final int NMAX = 60;
    private static final Path DDK_DIR = Path.of("data/raw/ddk");
    private static final Path OUT = Path.of("data/processed/filter/filter_compare.txt");

    private static Map<String, CorrectedSeries.Series> series;
    private static GridSeries jpl;
    private static GridSeries csr;

    @BeforeAll
    static void load() throws IOException {
        Optional<Path> j = RawCorrectedSeries.latest(RawCorrectedSeries.RAW.resolve("mascons/JPL"),
                "GRCTellus.JPL.*.nc");
        Optional<Path> c = RawCorrectedSeries.latest(RawCorrectedSeries.RAW.resolve("mascons/CSR"),
                "CSR_GRACE_GRACE-FO_RL0603_Mascons_all-corrections.nc");
        assumeTrue(j.isPresent() && c.isPresent() && Files.isDirectory(DDK_DIR), "немає масконів або DDK");
        series = RawCorrectedSeries.build(RawCorrectedSeries.gia());
        jpl = MasconReader.readEwh(j.get(), UKRAINE);
        csr = MasconReader.readEwh(c.get(), UKRAINE);
    }

    private static List<FilterChain> variants() throws IOException {
        List<FilterChain> v = new ArrayList<>();
        v.add(FilterChain.none());
        for (double r : new double[] {200e3, 300e3, 400e3, 500e3}) {
            v.add(FilterChain.gauss(r));
        }
        for (double r : new double[] {0, 200e3, 300e3, 400e3}) {
            v.add(FilterChain.destripedGauss(DestripingFilter.swensonWahr2006(), r));
        }
        for (DdkFilter.Level level : DdkFilter.Level.values()) {
            v.add(FilterChain.ddk(level, DDK_DIR));
        }
        return v;
    }

    /** Середнє з вагами площ по сітці. */
    private static double areaMean(GeographicGrid g, double[][] v) {
        double sum = 0;
        double area = 0;
        for (int i = 0; i < g.nlat(); i++) {
            for (int j = 0; j < g.nlon(); j++) {
                sum += g.cellArea(i, j) * v[i][j];
                area += g.cellArea(i, j);
            }
        }
        return sum / area;
    }

    private static Map<YearMonth, Integer> index(GridSeries s) {
        Map<YearMonth, Integer> m = new HashMap<>();
        for (int k = 0; k < s.size(); k++) {
            m.put(YearMonth.from(s.time()[k]), k);
        }
        return m;
    }

    /** Тренд (мм/рік) і річна амплітуда (мм) за МНК. */
    private static double[] trendAndAnnual(double[] t, double[] y) {
        double[][] x = new double[t.length][3];
        for (int k = 0; k < t.length; k++) {
            x[k][0] = t[k] - 2015;
            x[k][1] = Math.cos(2 * Math.PI * t[k]);
            x[k][2] = Math.sin(2 * Math.PI * t[k]);
        }
        OLSMultipleLinearRegression ols = new OLSMultipleLinearRegression();
        ols.newSampleData(y, x);
        double[] b = ols.estimateRegressionParameters();
        return new double[] {b[1], Math.hypot(b[2], b[3])};
    }

    /** СКВ різниці після вирівнювання середніх. */
    private static double rmsDiff(double[] a, double[] b) {
        double ma = 0;
        double mb = 0;
        for (int k = 0; k < a.length; k++) {
            ma += a[k];
            mb += b[k];
        }
        ma /= a.length;
        mb /= b.length;
        double s = 0;
        for (int k = 0; k < a.length; k++) {
            double d = (a[k] - ma) - (b[k] - mb);
            s += d * d;
        }
        return Math.sqrt(s / a.length);
    }

    /** Показники одного центру й варіанта. */
    private record Row(String centre, String filter, int months, double rJpl, double rmsJpl, double rCsr,
                       double rmsCsr, double trend, double trendJpl, double trendCsr, double amp, double ampJpl,
                       double ampCsr, double cellR, double cellRms) {
    }

    private static Row evaluate(String centre, CorrectedSeries.Series s, FilterChain f, double[] ewh) {
        GeographicGrid g = jpl.grid();
        double[] w = f.degreeWeights(s.radius(), NMAX);
        double[] weights = new double[NMAX + 1];
        for (int n = 0; n <= NMAX; n++) {
            weights[n] = ewh[n] * w[n];
        }
        Map<YearMonth, Integer> ij = index(jpl);
        Map<YearMonth, Integer> ic = index(csr);
        List<double[][]> own = new ArrayList<>();
        List<double[][]> masc = new ArrayList<>();
        List<double[]> reg = new ArrayList<>(); // t, own, jpl, csr
        for (CorrectedSeries.Month m : s.months()) {
            Integer kj = ij.get(m.month());
            Integer kc = ic.get(m.month());
            if (kj == null || kc == null) {
                continue;
            }
            double[][] v = ShSynthesis.grid(f.apply(m.anomalies()), weights, g);
            own.add(v);
            masc.add(jpl.values()[kj]);
            reg.add(new double[] {m.midYear(), areaMean(g, v), areaMean(g, jpl.values()[kj]),
                areaMean(csr.grid(), csr.values()[kc])});
        }
        int n = reg.size();
        double[] t = new double[n];
        double[] a = new double[n];
        double[] bj = new double[n];
        double[] bc = new double[n];
        for (int k = 0; k < n; k++) {
            t[k] = reg.get(k)[0];
            a[k] = reg.get(k)[1];
            bj[k] = reg.get(k)[2];
            bc[k] = reg.get(k)[3];
        }
        PearsonsCorrelation pc = new PearsonsCorrelation();
        double[] ta = trendAndAnnual(t, a);
        double[] tj = trendAndAnnual(t, bj);
        double[] tc = trendAndAnnual(t, bc);
        // За клітинками.
        double sumR = 0;
        double sumRms = 0;
        int cells = 0;
        for (int i = 0; i < g.nlat(); i++) {
            for (int j = 0; j < g.nlon(); j++) {
                double[] x = new double[n];
                double[] y = new double[n];
                boolean ok = true;
                for (int k = 0; k < n; k++) {
                    x[k] = own.get(k)[i][j];
                    y[k] = masc.get(k)[i][j];
                    ok &= Double.isFinite(y[k]);
                }
                if (ok) {
                    sumR += pc.correlation(x, y);
                    sumRms += rmsDiff(x, y);
                    cells++;
                }
            }
        }
        return new Row(centre, f.name(), n, pc.correlation(a, bj), rmsDiff(a, bj), pc.correlation(a, bc),
                rmsDiff(a, bc), ta[0], tj[0], tc[0], ta[1], tj[1], tc[1], sumR / cells, sumRms / cells);
    }

    @Test
    void compareFiltersWithMascons() throws IOException {
        List<FilterChain> variants = variants();
        List<Row> rows = new ArrayList<>();
        for (Map.Entry<String, CorrectedSeries.Series> e : series.entrySet()) {
            double[] ewh = RawCorrectedSeries.ewhWeights(LoveNumbers.Set.LOADDEF2019, e.getValue().radius(), NMAX);
            for (FilterChain f : variants) {
                rows.add(evaluate(e.getKey(), e.getValue(), f, ewh));
            }
        }
        Files.createDirectories(OUT.getParent());
        String header = "# centre filter months r_jpl rms_jpl r_csr rms_csr trend trend_jpl trend_csr amp amp_jpl "
                + "amp_csr cell_r cell_rms   (мм, мм/рік; регіон 44–53N 22–41E; n ≤ 60; LoadDef CF)";
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(OUT))) {
            out.println(header);
            System.out.println(header);
            for (Row r : rows) {
                String line = String.format(Locale.ROOT, "%s %-8s %d %.4f %.2f %.4f %.2f %.3f %.3f %.3f %.2f %.2f %.2f "
                        + "%.4f %.2f", r.centre(), r.filter(), r.months(), r.rJpl(), r.rmsJpl(), r.rCsr(), r.rmsCsr(),
                        r.trend(), r.trendJpl(), r.trendCsr(), r.amp(), r.ampJpl(), r.ampCsr(), r.cellR(),
                        r.cellRms());
                out.println(line);
                System.out.println(line);
            }
        }
        // Ціль плану: для згладжених варіантів кореляція середнього по регіону з масконами JPL > 0,9.
        for (Row r : rows) {
            if (!r.filter().equals("NONE") && !r.filter().equals("DS")) {
                assertTrue(r.rJpl() > 0.9, r.centre() + " " + r.filter() + ": r = " + r.rJpl());
            }
        }
    }
}
