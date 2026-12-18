package ua.geodesy.gracegw.hydro;

import java.util.List;

/**
 * Аномалія запасів підземних вод (план, розд. 4, крок 4; Rodell et al., 2009 [перевірити]):
 * <pre>  ΔGWS(t) = k·ΔTWS_GRACE(t) − ΔSM(t) − ΔSWE(t) − ΔCWS(t),</pre>
 * де k — коефіцієнт підсилення ({@link GainFactors}), а ΔSM, ΔSWE, ΔCWS — аномалії моделі суші без
 * згладжування, осереднені по тому самому регіону. Усі аномалії — відносно того самого опорного періоду.
 *
 * <p>З поверхневими водами (водосховища, {@link SurfaceWater}):
 * <pre>  ΔGWS(t) = k·[ΔTWS_GRACE(t) − ΔSWS_f(t)] − ΔSM(t) − ΔSWE(t) − ΔCWS(t),</pre>
 * де ΔSWS_f — маса водосховищ після того самого шляху даних GRACE (фільтр, N). Її віднімають до множення
 * на k: k оцінено для розподіленої маси суші, а для зосередженої маси водосховища підсилення інше; повну
 * масу водосховища вже враховано у ΔSWS_f точно тим шляхом, яким її бачить GRACE.
 *
 * <p>Ансамбль — кілька варіантів (центри обробки × моделі суші × фільтри). Його середнє — оцінка
 * GWSA, а розкид — оцінка систематичної похибки (план, розд. 5).
 */
public final class Gwsa {

    /**
     * Статистики ансамблю за моментами часу (NaN-члени пропускаються).
     *
     * @param spread стандартне відхилення членів (дільник n − 1; 0 для одного члена)
     * @param count кількість членів з даними
     */
    public record Ensemble(double[] mean, double[] spread, double[] min, double[] max, int[] count) {
    }

    private Gwsa() {
    }

    /** ΔGWS = k·ΔTWS − ΔSM − ΔSWE − ΔCWS; NaN у будь-якому ряді дає NaN. */
    public static double[] compute(double[] twsa, double gain, double[] sm, double[] swe, double[] cws) {
        int n = twsa.length;
        if (sm.length != n || swe.length != n || cws.length != n) {
            throw new IllegalArgumentException("Ряди різної довжини");
        }
        double[] g = new double[n];
        for (int k = 0; k < n; k++) {
            g[k] = gain * twsa[k] - sm[k] - swe[k] - cws[k];
        }
        return g;
    }

    /**
     * ΔGWS = k·(ΔTWS − ΔSWS_f) − ΔSM − ΔSWE − ΔCWS; NaN у будь-якому ряді дає NaN.
     *
     * @param swsFiltered маса водосховищ після шляху даних GRACE, мм
     */
    public static double[] compute(double[] twsa, double gain, double[] sm, double[] swe, double[] cws,
            double[] swsFiltered) {
        if (swsFiltered.length != twsa.length) {
            throw new IllegalArgumentException("Ряди різної довжини");
        }
        double[] reduced = new double[twsa.length];
        for (int k = 0; k < twsa.length; k++) {
            reduced[k] = twsa[k] - swsFiltered[k];
        }
        return compute(reduced, gain, sm, swe, cws);
    }

    /** Середнє, розкид і межі ансамблю рядів однакової довжини. */
    public static Ensemble ensemble(List<double[]> members) {
        if (members.isEmpty()) {
            throw new IllegalArgumentException("Порожній ансамбль");
        }
        int n = members.get(0).length;
        for (double[] m : members) {
            if (m.length != n) {
                throw new IllegalArgumentException("Члени ансамблю різної довжини");
            }
        }
        double[] mean = new double[n];
        double[] sd = new double[n];
        double[] lo = new double[n];
        double[] hi = new double[n];
        int[] cnt = new int[n];
        for (int k = 0; k < n; k++) {
            double s = 0;
            double min = Double.POSITIVE_INFINITY;
            double max = Double.NEGATIVE_INFINITY;
            int c = 0;
            for (double[] m : members) {
                if (!Double.isNaN(m[k])) {
                    s += m[k];
                    min = Math.min(min, m[k]);
                    max = Math.max(max, m[k]);
                    c++;
                }
            }
            cnt[k] = c;
            if (c == 0) {
                mean[k] = sd[k] = lo[k] = hi[k] = Double.NaN;
                continue;
            }
            double mu = s / c;
            double ss = 0;
            for (double[] m : members) {
                if (!Double.isNaN(m[k])) {
                    ss += (m[k] - mu) * (m[k] - mu);
                }
            }
            mean[k] = mu;
            sd[k] = c > 1 ? Math.sqrt(ss / (c - 1)) : 0.0;
            lo[k] = min;
            hi[k] = max;
        }
        return new Ensemble(mean, sd, lo, hi, cnt);
    }
}
