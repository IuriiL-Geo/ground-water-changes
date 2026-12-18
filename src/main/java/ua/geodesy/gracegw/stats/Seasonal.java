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
}
