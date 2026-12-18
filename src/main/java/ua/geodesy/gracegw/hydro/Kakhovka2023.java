package ua.geodesy.gracegw.hydro;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.stat.regression.OLSMultipleLinearRegression;

/**
 * Відгук запасів на знищення греблі Каховської ГЕС російськими військами 6 червня 2023 р. (Tretyak et al.,
 * 2026): відхилення регіонального ряду від моделі «до події», продовженої на місяці після події
 * (гіпотеза Г4 плану).
 *
 * <p>Модель — зсув, лінійний тренд, річна і піврічна гармоніки (план, розд. 4), оцінена МНК за місяцями
 * {@link #FIT_START} … місяць перед {@link #EVENT_MONTH}, тобто лише за даними GRACE-FO: так зміна
 * місії не впливає на модель, а п'ять років дають стійкі гармоніки. Відхилення — ряд мінус модель;
 * у вікні моделі воно є залишком моделі, після події — відгуком на подію разом із похибкою продовження
 * тренду і міжрічною мінливістю (оцінка — СКВ залишків {@link Departure#residualSd()}).
 *
 * <p>Застосовується окремо до k·TWSA, k·SWS_f і SM+SWE+CWS; через лінійність відхилення GWSA
 * дорівнює комбінації відхилень складників.
 */
public final class Kakhovka2023 {

    /** Перший місяць моделі: перший повний місяць GRACE-FO (червень 2018 р.). */
    public static final YearMonth FIT_START = YearMonth.of(2018, 6);

    /** Місяць події: гребля знищена 6 червня 2023 р. ({@link Reservoir#KAKHOVKA_DAM_DESTRUCTION}). */
    public static final YearMonth EVENT_MONTH = YearMonth.from(Reservoir.KAKHOVKA_DAM_DESTRUCTION);

    /** Місяці «до» події для аномалії сезонної зміни: квітень і травень (рівень водосховища ще повний). */
    public static final java.time.Month[] BEFORE = {java.time.Month.APRIL, java.time.Month.MAY};

    /**
     * Місяці «після»: липень і серпень. Червень пропущено, бо він містить 5 днів до події і спорожнення
     * (≈ 30 діб; Yi et al., 2025).
     */
    public static final java.time.Month[] AFTER = {java.time.Month.JULY, java.time.Month.AUGUST};

    /** Найменша кількість місяців моделі: три роки для 6 параметрів із сезонними гармоніками. */
    static final int MIN_FIT_MONTHS = 36;

    /** Опорна епоха тренду, рік (середина вікна моделі): зменшує кореляцію зсуву і тренду. */
    private static final double TREND_EPOCH = 2021.0;

    /**
     * Відхилення від моделі на всіх місяцях (NaN до {@link #FIT_START} і там, де немає даних), СКВ
     * залишків у вікні моделі (дільник n − 6) і кількість місяців моделі.
     */
    public record Departure(double[] departure, double residualSd, int fitMonths) {
    }

    private Kakhovka2023() {
    }

    private static double[] regressors(double t) {
        double w = 2 * Math.PI * t;
        return new double[] {t - TREND_EPOCH, Math.cos(w), Math.sin(w), Math.cos(2 * w), Math.sin(2 * w)};
    }

    /**
     * Відхилення ряду від моделі «до події».
     *
     * @param months місяці ряду (середина місяця — {@link ModelStorage#midMonth})
     * @param y      значення, мм (NaN — немає даних)
     * @throws IllegalArgumentException якщо у вікні моделі менше {@link #MIN_FIT_MONTHS} місяців
     */
    public static Departure departure(List<YearMonth> months, double[] y) {
        if (months.size() != y.length) {
            throw new IllegalArgumentException("Різна кількість місяців і значень");
        }
        List<double[]> x = new ArrayList<>();
        List<Double> v = new ArrayList<>();
        for (int k = 0; k < y.length; k++) {
            YearMonth m = months.get(k);
            if (!m.isBefore(FIT_START) && m.isBefore(EVENT_MONTH) && !Double.isNaN(y[k])) {
                x.add(regressors(ModelStorage.midMonth(m)));
                v.add(y[k]);
            }
        }
        if (x.size() < MIN_FIT_MONTHS) {
            throw new IllegalArgumentException("У вікні моделі " + x.size() + " місяців, потрібно ≥ " + MIN_FIT_MONTHS);
        }
        OLSMultipleLinearRegression ols = new OLSMultipleLinearRegression();
        ols.newSampleData(v.stream().mapToDouble(Double::doubleValue).toArray(), x.toArray(new double[0][]));
        double[] b = ols.estimateRegressionParameters();
        double[] r = ols.estimateResiduals();
        double ss = 0;
        for (double e : r) {
            ss += e * e;
        }
        double sd = Math.sqrt(ss / (r.length - b.length));
        double[] d = new double[y.length];
        for (int k = 0; k < y.length; k++) {
            if (months.get(k).isBefore(FIT_START) || Double.isNaN(y[k])) {
                d[k] = Double.NaN;
                continue;
            }
            double[] z = regressors(ModelStorage.midMonth(months.get(k)));
            double model = b[0];
            for (int i = 0; i < z.length; i++) {
                model += b[i + 1] * z[i];
            }
            d[k] = y[k] - model;
        }
        return new Departure(d, sd, x.size());
    }

    /**
     * Аномалія сезонної зміни: Δ(рік) = середнє за {@link #AFTER} − середнє за {@link #BEFORE} того самого
     * року; аномалія = Δ(2023) − середнє Δ інших років. Сезонний хід і лінійний тренд (однаковий приріст
     * за ті самі 3 місяці щороку) віднімаються; лишаються подія і міжрічна мінливість, яку характеризує
     * стандартне відхилення Δ інших років.
     *
     * @param anomaly     Δ(2023) − середнє Δ інших років, мм
     * @param otherYearsSd стандартне відхилення Δ інших років (дільник n − 1), мм
     * @param otherYears  кількість інших років з даними в обох вікнах
     */
    public record ChangeAnomaly(double anomaly, double otherYearsSd, int otherYears) {
    }

    /** Аномалія сезонної зміни ряду; роки без жодного місяця одного з вікон пропускаються. */
    public static ChangeAnomaly changeAnomaly(List<YearMonth> months, double[] y) {
        java.util.TreeMap<Integer, double[]> acc = new java.util.TreeMap<>();   // рік → {сума до, n до, сума після, n після}
        for (int k = 0; k < y.length; k++) {
            if (Double.isNaN(y[k])) {
                continue;
            }
            YearMonth m = months.get(k);
            int slot = java.util.Arrays.asList(BEFORE).contains(m.getMonth()) ? 0
                    : java.util.Arrays.asList(AFTER).contains(m.getMonth()) ? 2 : -1;
            if (slot >= 0) {
                double[] a = acc.computeIfAbsent(m.getYear(), x -> new double[4]);
                a[slot] += y[k];
                a[slot + 1]++;
            }
        }
        int event = EVENT_MONTH.getYear();
        double eventDelta = Double.NaN;
        List<Double> others = new ArrayList<>();
        for (java.util.Map.Entry<Integer, double[]> e : acc.entrySet()) {
            double[] a = e.getValue();
            if (a[1] == 0 || a[3] == 0) {
                continue;
            }
            double d = a[2] / a[3] - a[0] / a[1];
            if (e.getKey() == event) {
                eventDelta = d;
            } else {
                others.add(d);
            }
        }
        if (Double.isNaN(eventDelta) || others.size() < 2) {
            throw new IllegalArgumentException("Немає даних за " + event + " р. або менше двох інших років");
        }
        double mean = others.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
        double ss = others.stream().mapToDouble(d -> (d - mean) * (d - mean)).sum();
        return new ChangeAnomaly(eventDelta - mean, Math.sqrt(ss / (others.size() - 1)), others.size());
    }

    /** Середнє значень за місяці {@code from} … {@code to} включно (NaN пропускаються; NaN, якщо немає). */
    public static double mean(List<YearMonth> months, double[] values, YearMonth from, YearMonth to) {
        double s = 0;
        int n = 0;
        for (int k = 0; k < values.length; k++) {
            YearMonth m = months.get(k);
            if (!m.isBefore(from) && !m.isAfter(to) && !Double.isNaN(values[k])) {
                s += values[k];
                n++;
            }
        }
        return n > 0 ? s / n : Double.NaN;
    }
}
