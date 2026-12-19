package ua.geodesy.gracegw.gnss;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import ua.geodesy.gracegw.io.DecimalYear;
import ua.geodesy.gracegw.stats.HarmonicFit;

/**
 * Очищення щодобового ряду висот станції і місячні середні.
 * <ol>
 *   <li>Модель {@link HarmonicFit}: зсув, тренд, річна й піврічна гармоніки, стрибки в дати з steps.txt NGL
 *       (обладнання й землетруси; близькі дати об'єднано, {@link GnssConstants#MIN_STEP_SEPARATION_DAYS}).</li>
 *   <li>Ітераційне вилучення викидів: залишки поза [Q1 − 3·IQR, Q3 + 3·IQR] (Klos et al., 2026, розд. 2.3, крок 2),
 *       до сталого набору або {@link GnssConstants#MAX_OUTLIER_ITERATIONS} ітерацій.</li>
 *   <li>Від ряду віднімаються лише оцінені стрибки: тренд і сезонні коливання лишаються.</li>
 * </ol>
 * Епоха добового розв'язку — середина доби (MJD + 0,5); стрибок у дату D діє з початку доби D.
 */
public final class StationSeries {

    /** Половина доби: епоха добового розв'язку — його середина. */
    private static final double HALF_DAY = 0.5;

    private StationSeries() {
    }

    /**
     * Очищений ряд.
     *
     * @param mjd доби (MJD, ціле — початок доби)
     * @param t епохи, десятковий рік (середина доби)
     * @param upMm висота мінус оцінені стрибки, мм; викиди — NaN
     * @param sigmaMm σ висоти, мм
     * @param stepEpochs епохи стрибків у моделі (після об'єднання), десятковий рік
     * @param stepSizes оцінені стрибки, мм (NaN — не оцінено)
     * @param outliers кількість вилучених викидів
     * @param fit остання модель
     */
    public record Cleaned(String site, double[] mjd, double[] t, double[] upMm, double[] sigmaMm, double[] stepEpochs,
            double[] stepSizes, int outliers, HarmonicFit.Result fit) {
    }

    /**
     * Місячні середні на неперервній осі місяців від першого до останнього.
     *
     * @param mm середнє за місяць або NaN, якщо діб менше порогу
     * @param days кількість діб із даними в місяці
     */
    public record Monthly(List<YearMonth> months, double[] mm, int[] days) {
    }

    /**
     * Очищення ряду висот NGL.
     *
     * @param mjd доби розв'язків (MJD)
     * @param upM висота, м
     * @param sigmaM σ висоти, м
     * @param steps дати можливих стрибків (у будь-якому порядку, з повтореннями)
     * @param tRef опорна епоха тренду, десятковий рік
     */
    public static Cleaned clean(String site, double[] mjd, double[] upM, double[] sigmaM, List<LocalDate> steps,
            double tRef) {
        int n = mjd.length;
        double[] t = new double[n];
        double[] y = new double[n];
        double[] s = new double[n];
        for (int i = 0; i < n; i++) {
            t[i] = DecimalYear.of(DecimalYear.fromMjd(mjd[i] + HALF_DAY));
            y[i] = upM[i] * GnssConstants.MM_PER_M;
            s[i] = sigmaM[i] * GnssConstants.MM_PER_M;
        }
        double tMin = Arrays.stream(t).min().orElseThrow();
        double tMax = Arrays.stream(t).max().orElseThrow();
        double[] epochs = stepEpochs(steps, tMin, tMax);

        int outliers = 0;
        HarmonicFit.Result fit = HarmonicFit.fit(t, y, s, tRef, true, epochs);
        for (int it = 0; it < GnssConstants.MAX_OUTLIER_ITERATIONS; it++) {
            double[] model = fit.model(t);
            double[] r = new double[n];
            for (int i = 0; i < n; i++) {
                r[i] = y[i] - model[i];
            }
            double[] fence = fences(r);
            int found = 0;
            for (int i = 0; i < n; i++) {
                if (!Double.isNaN(r[i]) && (r[i] < fence[0] || r[i] > fence[1])) {
                    y[i] = Double.NaN;
                    found++;
                }
            }
            if (found == 0) {
                break;
            }
            outliers += found;
            fit = HarmonicFit.fit(t, y, s, tRef, true, epochs);
        }
        for (int i = 0; i < n; i++) {
            y[i] -= fit.stepsAt(t[i]);
        }
        return new Cleaned(site, mjd.clone(), t, y, s, epochs, fit.steps(), outliers, fit);
    }

    /**
     * Епохи стрибків (початок доби, десятковий рік) усередині ряду (tMin, tMax], за зростанням; дати, ближчі за
     * {@link GnssConstants#MIN_STEP_SEPARATION_DAYS} до попередньої прийнятої, відкидаються.
     */
    static double[] stepEpochs(List<LocalDate> steps, double tMin, double tMax) {
        List<Double> out = new ArrayList<>();
        LocalDate last = null;
        for (LocalDate d : new TreeSet<>(steps)) {
            double e = DecimalYear.of(d.atStartOfDay());
            if (e <= tMin || e > tMax) {
                continue;
            }
            if (last != null && ChronoUnit.DAYS.between(last, d) < GnssConstants.MIN_STEP_SEPARATION_DAYS) {
                continue;
            }
            out.add(e);
            last = d;
        }
        return out.stream().mapToDouble(Double::doubleValue).toArray();
    }

    /**
     * Місячні середні (просте середнє добових значень без NaN).
     *
     * @param minDays найменша кількість діб у місяці
     */
    public static Monthly monthly(double[] mjd, double[] y, int minDays) {
        YearMonth first = null;
        YearMonth last = null;
        for (int i = 0; i < mjd.length; i++) {
            YearMonth m = month(mjd[i]);
            first = first == null || m.isBefore(first) ? m : first;
            last = last == null || m.isAfter(last) ? m : last;
        }
        int nm = (int) ChronoUnit.MONTHS.between(first, last) + 1;
        double[] sum = new double[nm];
        int[] cnt = new int[nm];
        for (int i = 0; i < mjd.length; i++) {
            if (Double.isNaN(y[i])) {
                continue;
            }
            int k = (int) ChronoUnit.MONTHS.between(first, month(mjd[i]));
            sum[k] += y[i];
            cnt[k]++;
        }
        List<YearMonth> months = new ArrayList<>(nm);
        double[] mean = new double[nm];
        for (int k = 0; k < nm; k++) {
            months.add(first.plusMonths(k));
            mean[k] = cnt[k] >= minDays ? sum[k] / cnt[k] : Double.NaN;
        }
        return new Monthly(List.copyOf(months), mean, cnt);
    }

    private static YearMonth month(double mjd) {
        LocalDateTime d = DecimalYear.fromMjd(mjd);
        return YearMonth.of(d.getYear(), d.getMonth());
    }

    /** Межі [Q1 − f·IQR, Q3 + f·IQR] значень без NaN (квантилі з лінійною інтерполяцією). */
    static double[] fences(double[] r) {
        double[] v = Arrays.stream(r).filter(x -> !Double.isNaN(x)).sorted().toArray();
        double q1 = quantile(v, GnssConstants.Q1);
        double q3 = quantile(v, GnssConstants.Q3);
        double iqr = q3 - q1;
        return new double[] {q1 - GnssConstants.IQR_FACTOR * iqr, q3 + GnssConstants.IQR_FACTOR * iqr};
    }

    private static double quantile(double[] sorted, double q) {
        double pos = q * (sorted.length - 1);
        int lo = (int) Math.floor(pos);
        int hi = Math.min(lo + 1, sorted.length - 1);
        return sorted[lo] + (pos - lo) * (sorted[hi] - sorted[lo]);
    }
}
