package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import ua.geodesy.gracegw.io.NetcdfGridReader.Region;
import ua.geodesy.gracegw.sh.GeographicGrid;

/**
 * Перевірка {@link NetcdfGridReader} на масконах JPL RL06.3Mv04 CRI і CSR RL06.3 у
 * {@code data/raw/mascons} (сценарій {@code scripts/download/mascons.sh}). Звичайний
 * {@code ./mvnw test} цей клас не запускає (суфікс IT); запуск: {@code ./mvnw test -Dtest=MasconIT}.
 * Без даних тест пропускається.
 */
class MasconIT {

    private static final Path RAW = Path.of("data/raw/mascons");

    /** Прямокутник, що охоплює Україну. */
    private static final Region UKRAINE = new Region(44, 53, 22, 41);

    /** Опорний період, від якого обидва центри відраховують аномалії (атрибут time_mean_removed). */
    private static final double REF_START = 2004.0;
    private static final double REF_END = 2010.0;

    /** Найсвіжіший файл за шаблоном у каталозі та його підкаталогах (за назвою, тобто за датою). */
    private static Optional<Path> latest(Path dir, String glob) throws IOException {
        if (!Files.isDirectory(dir)) {
            return Optional.empty();
        }
        var m = dir.getFileSystem().getPathMatcher("glob:" + glob);
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(p -> m.matches(p.getFileName())).max(Comparator.naturalOrder());
        }
    }

    /** Середнє з вагами площ клітинок для кожного місяця. */
    private static double[] areaMean(GridSeries s) {
        GeographicGrid g = s.grid();
        double[] out = new double[s.size()];
        for (int k = 0; k < s.size(); k++) {
            double sum = 0;
            double area = 0;
            for (int i = 0; i < g.nlat(); i++) {
                for (int j = 0; j < g.nlon(); j++) {
                    double v = s.values()[k][i][j];
                    if (!Double.isNaN(v)) {
                        sum += g.cellArea(i, j) * v;
                        area += g.cellArea(i, j);
                    }
                }
            }
            out[k] = sum / area;
        }
        return out;
    }

    private static double referenceMean(GridSeries s, double[] series) {
        double sum = 0;
        int n = 0;
        for (int k = 0; k < s.size(); k++) {
            double t = s.decimalYear(k);
            if (t >= REF_START && t < REF_END) {
                sum += series[k];
                n++;
            }
        }
        return sum / n;
    }

    private static void checkSeries(String label, GridSeries s, double step, int months) {
        GeographicGrid g = s.grid();
        assertEquals("mm", s.units(), label);
        assertEquals(step, g.latitude(1) - g.latitude(0), 1e-9, label);
        assertEquals(step, g.longitude(1) - g.longitude(0), 1e-9, label);
        assertEquals(Math.round(9 / step), g.nlat(), label);
        assertEquals(Math.round(19 / step), g.nlon(), label);
        assertEquals(months, s.size(), label);
        assertTrue(s.hasBounds(), label);
        for (int k = 1; k < s.size(); k++) {
            assertTrue(s.time()[k].isAfter(s.time()[k - 1]), label + ": час не зростає біля " + k);
        }
        double max = 0;
        int nan = 0;
        for (double[][] layer : s.values()) {
            for (double[] row : layer) {
                for (double v : row) {
                    if (Double.isNaN(v)) {
                        nan++;
                    } else {
                        max = Math.max(max, Math.abs(v));
                    }
                }
            }
        }
        System.out.printf("%s: %d міс. (%s — %s), сітка %d × %d, крок %.2f°, NaN %d, max |EWH| %.0f мм%n",
                label, s.size(), s.time()[0].toLocalDate(), s.time()[s.size() - 1].toLocalDate(),
                g.nlat(), g.nlon(), step, nan, max);
        assertEquals(0, nan, label + ": пропуски над Україною");
        // Сезонні коливання TWSA над Україною — десятки, а не тисячі мм.
        assertTrue(max < 1000, label + ": max |EWH| = " + max);
    }

    @Test
    void jplAndCsrOverUkraine() throws IOException {
        Optional<Path> jpl = latest(RAW.resolve("JPL"), "GRCTellus.JPL.*.MSCNv04CRI.nc");
        Optional<Path> csr = latest(RAW.resolve("CSR"), "CSR_GRACE_GRACE-FO_RL0603_Mascons_all-corrections.nc");
        assumeTrue(jpl.isPresent() && csr.isPresent(), "немає масконів у data/raw/mascons");

        GridSeries j = MasconReader.readEwh(jpl.get(), UKRAINE);
        GridSeries c = MasconReader.readEwh(csr.get(), UKRAINE);
        GridSeries cRaw = NetcdfGridReader.readEwh(csr.get(), "lwe_thickness", UKRAINE);
        System.out.printf("Густина води у файлах: JPL %.0f, CSR %.0f кг/м³%n",
                MasconReader.waterDensity(jpl.get()), MasconReader.waterDensity(csr.get()));
        checkSeries("JPL", j, 0.5, j.size());
        checkSeries("CSR", c, 0.25, j.size());
        assertEquals(j.size(), c.size(), "різна кількість місяців JPL і CSR");

        double[] mj = areaMean(j);
        double[] mc = areaMean(c);
        double refJ = referenceMean(j, mj);
        double refC = referenceMean(c, mc);
        double r = new org.hipparchus.stat.correlation.PearsonsCorrelation().correlation(mj, mc);
        double rms = 0;
        double maxDt = 0;
        for (int k = 0; k < mj.length; k++) {
            rms += (mj[k] - mc[k]) * (mj[k] - mc[k]);
            maxDt = Math.max(maxDt, Math.abs(j.decimalYear(k) - c.decimalYear(k)));
        }
        rms = Math.sqrt(rms / mj.length);
        // Вплив перерахунку CSR до ρw = 1000 кг/м³: нахил регресії CSR на JPL, відношення СКВ і СКВ різниці.
        double[] mcRaw = areaMean(cRaw);
        var reg = new org.hipparchus.stat.regression.SimpleRegression(false);
        var regRaw = new org.hipparchus.stat.regression.SimpleRegression(false);
        var sd = new org.hipparchus.stat.descriptive.moment.StandardDeviation();
        double rmsRaw = 0;
        for (int k = 0; k < mj.length; k++) {
            reg.addData(mj[k], mc[k]);
            regRaw.addData(mj[k], mcRaw[k]);
            rmsRaw += (mj[k] - mcRaw[k]) * (mj[k] - mcRaw[k]);
        }
        rmsRaw = Math.sqrt(rmsRaw / mj.length);
        System.out.printf("CSR до перерахунку (ρ = 1025): нахил на JPL %.4f, СКВ CSR/JPL %.4f, СКВ різниці %.2f мм%n",
                regRaw.getSlope(), sd.evaluate(mcRaw) / sd.evaluate(mj), rmsRaw);
        System.out.printf("CSR після (ρw = 1000):        нахил на JPL %.4f, СКВ CSR/JPL %.4f, СКВ різниці %.2f мм%n",
                reg.getSlope(), sd.evaluate(mc) / sd.evaluate(mj), rms);
        System.out.printf("Середнє за %.0f–%.0f: JPL %.2f мм, CSR %.2f мм; r(JPL, CSR) = %.3f, СКВ різниці %.1f мм, "
                + "max розбіжність середин місяців %.4f року%n", REF_START, REF_END - 1, refJ, refC, r, rms, maxDt);
        // Обидва центри віднімають середнє за 2004.000–2009.999: регіональне середнє за цей період ≈ 0.
        assertTrue(Math.abs(refJ) < 5 && Math.abs(refC) < 5, "середнє за опорний період не ≈ 0");
        // Цільовий рівень узгодженості з плану (розд. 5): r > 0,9 для середнього по Україні.
        assertTrue(r > 0.9, "r(JPL, CSR) = " + r);

        // Для scripts/check/netcdf_gmt.sh: записати фрагменти в каталог, заданий властивістю.
        String out = System.getProperty(CHECK_DIR_PROPERTY);
        if (out != null) {
            Path d = Path.of(out);
            int last = j.size() - 1;
            // Окремий місяць — статичне двовимірне поле: GMT читає його без імені змінної.
            GridSeries month = GridSeries.ofField("ewh", "mm", "JPL RL06.3Mv04 CRI EWH, " + j.time()[last]
                    .toLocalDate(), j.grid(), j.values()[last]);
            NetcdfGridWriter.write(d.resolve("jpl_last_month.nc"), month, "Перевірка запису для GMT",
                    jpl.get().getFileName().toString());
            NetcdfGridWriter.write(d.resolve("csr_ukraine.nc"), c, "Перевірка запису для GMT",
                    csr.get().getFileName().toString());
            double[] tj = new double[j.size()];
            for (int k = 0; k < tj.length; k++) {
                tj[k] = j.decimalYear(k);
            }
            TimeSeriesText.write(d.resolve("ukraine_mean_jpl_csr.txt"), new TimeSeries(
                    "Середня EWH прямокутника 44–53° пн. ш., 22–41° сх. д.", "JPL RL06.3Mv04 CRI; CSR RL06.3",
                    java.util.List.of("jpl", "csr"), java.util.List.of("mm", "mm"), tj, new double[][] {mj, mc}));
        }
    }

    /** Системна властивість: каталог для файлів перевірки GMT (не задана — нічого не пишемо). */
    private static final String CHECK_DIR_PROPERTY = "gracegw.checkDir";

    @Test
    void jplScaleFactorAndMasks() throws IOException {
        Optional<Path> jpl = latest(RAW.resolve("JPL"), "GRCTellus.JPL.*.MSCNv04CRI.nc");
        Optional<Path> mask = latest(RAW.resolve("CSR"), "CSR_GRACE_GRACE-FO_RL06_Mascons_v02_LandMask.nc");
        assumeTrue(jpl.isPresent() && mask.isPresent(), "немає масконів у data/raw/mascons");

        GridSeries sf = NetcdfGridReader.read(jpl.get(), "scale_factor", UKRAINE);
        GridSeries lm = NetcdfGridReader.read(jpl.get(), "land_mask", UKRAINE);
        GridSeries csrMask = NetcdfGridReader.read(mask.get(), "LO_val", UKRAINE);
        assertTrue(!sf.hasTime() && !lm.hasTime() && !csrMask.hasTime());

        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        int land = 0;
        for (int i = 0; i < sf.grid().nlat(); i++) {
            for (int jj = 0; jj < sf.grid().nlon(); jj++) {
                double m = lm.values()[0][i][jj];
                assertTrue(m == 0 || m == 1, "land_mask не 0/1: " + m);
                if (m == 1) {
                    land++;
                    if (sf.values()[0][i][jj] <= 0) {
                        System.out.printf("JPL scale_factor ≤ 0 на суходолі: φ = %.2f°, λ = %.2f°: %.3f%n",
                                sf.grid().latitude(i), sf.grid().longitude(jj), sf.values()[0][i][jj]);
                    }
                    min = Math.min(min, sf.values()[0][i][jj]);
                    max = Math.max(max, sf.values()[0][i][jj]);
                }
            }
        }
        int csrLand = 0;
        for (double[] row : csrMask.values()[0]) {
            for (double v : row) {
                assertTrue(v == 0 || v == 1, "LO_val не 0/1: " + v);
                csrLand += (int) v;
            }
        }
        System.out.printf("JPL: суходіл %d з %d клітинок, scale_factor на суходолі %.2f…%.2f; "
                + "CSR: суходіл %d з %d клітинок%n", land, sf.grid().nlat() * sf.grid().nlon(), min, max,
                csrLand, csrMask.grid().nlat() * csrMask.grid().nlon());
        // Україна — переважно суходіл (Чорне й Азовське моря — на півдні прямокутника).
        assertTrue(land > sf.grid().nlat() * sf.grid().nlon() / 2);
        // Коефіцієнти JPL не обов'язково додатні: у файлі valid_min = −2,25 (масштабування за моделлю CLM
        // дає від'ємні значення там, де модельний сигнал малий). Перевіряємо лише скінченність і межі.
        assertTrue(Double.isFinite(min) && Double.isFinite(max) && min > -3 && max < 25,
                "scale_factor поза межами valid_min/valid_max файлу");
    }
}
