package ua.geodesy.gracegw.stats;

import java.time.YearMonth;
import java.util.List;

/** Середній сезонний хід (кліматологія календарних місяців) і його вилучення з місячних рядів. */
public final class Seasonal {

    /** Кількість календарних місяців. */
    static final int MONTHS = 12;

    private Seasonal() {
    }

    /**
     * Ряд без середнього сезонного ходу: від кожного значення віднімається середнє всіх значень того самого
     * календарного місяця (за всі роки). NaN лишаються NaN; місяць без жодного значення — NaN.
     *
     * @throws IllegalArgumentException якщо довжини різні
     */
    public static double[] removeClimatology(List<YearMonth> months, double[] y) {
        if (months.size() != y.length) {
            throw new IllegalArgumentException("Різна кількість місяців і значень");
        }
        double[] sum = new double[MONTHS];
        int[] n = new int[MONTHS];
        for (int k = 0; k < y.length; k++) {
            if (!Double.isNaN(y[k])) {
                int m = months.get(k).getMonthValue() - 1;
                sum[m] += y[k];
                n[m]++;
            }
        }
        double[] out = new double[y.length];
        for (int k = 0; k < y.length; k++) {
            int m = months.get(k).getMonthValue() - 1;
            out[k] = Double.isNaN(y[k]) || n[m] == 0 ? Double.NaN : y[k] - sum[m] / n[m];
        }
        return out;
    }

    /**
     * Залишки після МНК-прямої y = a + b·t за значеннями без NaN (замкнений розв'язок простої лінійної
     * регресії: b = Σ(t − t̄)(y − ȳ) / Σ(t − t̄)², a = ȳ − b·t̄). NaN лишаються NaN; менше двох значень або
     * однакові моменти часу — увесь ряд NaN.
     *
     * @throws IllegalArgumentException якщо довжини різні
     */
    public static double[] removeTrend(double[] t, double[] y) {
        if (t.length != y.length) {
            throw new IllegalArgumentException("Різна кількість моментів часу і значень");
        }
        double st = 0;
        double sy = 0;
        int n = 0;
        for (int k = 0; k < y.length; k++) {
            if (!Double.isNaN(y[k])) {
                st += t[k];
                sy += y[k];
                n++;
            }
        }
        double[] out = new double[y.length];
        java.util.Arrays.fill(out, Double.NaN);
        if (n < 2) {
            return out;
        }
        double tm = st / n;
        double ym = sy / n;
        double stt = 0;
        double sty = 0;
        for (int k = 0; k < y.length; k++) {
            if (!Double.isNaN(y[k])) {
                stt += (t[k] - tm) * (t[k] - tm);
                sty += (t[k] - tm) * (y[k] - ym);
            }
        }
        if (stt == 0) {
            return out;
        }
        double b = sty / stt;
        for (int k = 0; k < y.length; k++) {
            if (!Double.isNaN(y[k])) {
                out[k] = y[k] - ym - b * (t[k] - tm);
            }
        }
        return out;
    }
}
