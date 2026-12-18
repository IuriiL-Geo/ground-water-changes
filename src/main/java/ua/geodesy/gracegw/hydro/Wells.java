package ua.geodesy.gracegw.hydro;

import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.SortedMap;
import ua.geodesy.gracegw.corr.ReferencePeriod;
import ua.geodesy.gracegw.io.EugmReader;

/**
 * Ряди рівнів свердловин для порівняння з GWSA (план, розд. 4, крок 5): відбір пунктів, місячні значення
 * на осі місяців GRACE, аномалії відносно опорного періоду, стандартизовані аномалії (z-оцінки) і середнє
 * по регіону. Пропуски не заповнюються: порівнюються лише місяці, де є обидва ряди.
 */
public final class Wells {

    /** Аномалії рівня, м, і чи відраховано їх від опорного періоду (а не від середнього всього ряду). */
    public record Anomaly(double[] values, boolean fullReference) {
    }

    private Wells() {
    }

    /**
     * Чи придатна свердловина: горизонт безнапірний або невідомого типу (напірні — confined, confined
     * subartesian, confined artesian — відкидаються) і глибина не більша за
     * {@link HydroConstants#WELL_MAX_DEPTH_M} (невідома глибина допускається).
     */
    public static boolean usable(EugmReader.Point p) {
        String type = p.aquiferType().toLowerCase(Locale.ROOT).replace(" ", "");
        boolean confined = type.contains("confined") && !type.startsWith("unconfined");
        return !confined && !(p.depth() > HydroConstants.WELL_MAX_DEPTH_M);
    }

    /** Кількість місяців ряду, не раніших за {@code from}. */
    public static int monthsSince(SortedMap<YearMonth, Double> levels, YearMonth from) {
        return levels.tailMap(from).size();
    }

    /** Значення ряду на осі місяців; місяці без вимірів — NaN. */
    public static double[] onAxis(SortedMap<YearMonth, Double> levels, List<YearMonth> axis) {
        double[] out = new double[axis.size()];
        for (int k = 0; k < out.length; k++) {
            Double v = levels.get(axis.get(k));
            out[k] = v == null ? Double.NaN : v;
        }
        return out;
    }

    /**
     * Аномалії відносно середнього за місяці опорного періоду (середина місяця — {@link ModelStorage#midMonth}),
     * якщо виміри є не менше ніж у {@link HydroConstants#WELL_MIN_REFERENCE_FRACTION} місяців періоду на осі;
     * інакше — відносно середнього всього ряду.
     */
    public static Anomaly anomaly(List<YearMonth> axis, double[] h, ReferencePeriod ref) {
        double refSum = 0;
        int refN = 0;
        int refMonths = 0;
        double allSum = 0;
        int allN = 0;
        for (int k = 0; k < h.length; k++) {
            boolean inRef = ref.contains(ModelStorage.midMonth(axis.get(k)));
            refMonths += inRef ? 1 : 0;
            if (Double.isNaN(h[k])) {
                continue;
            }
            allSum += h[k];
            allN++;
            if (inRef) {
                refSum += h[k];
                refN++;
            }
        }
        boolean full = refMonths > 0 && refN >= HydroConstants.WELL_MIN_REFERENCE_FRACTION * refMonths;
        double mean = full ? refSum / refN : allSum / allN;
        double[] out = new double[h.length];
        for (int k = 0; k < h.length; k++) {
            out[k] = h[k] - mean;
        }
        return new Anomaly(out, full);
    }

    /** Стандартизовані значення (x − середнє)/СКВ за наявними значеннями; СКВ з дільником n − 1. */
    public static double[] zScore(double[] x) {
        double s = 0;
        int n = 0;
        for (double v : x) {
            if (!Double.isNaN(v)) {
                s += v;
                n++;
            }
        }
        double mean = s / n;
        double ss = 0;
        for (double v : x) {
            if (!Double.isNaN(v)) {
                ss += (v - mean) * (v - mean);
            }
        }
        double sd = Math.sqrt(ss / (n - 1));
        double[] z = new double[x.length];
        for (int k = 0; k < x.length; k++) {
            z[k] = (x[k] - mean) / sd;
        }
        return z;
    }

    /**
     * Середнє рядів регіону за кожен місяць по наявних значеннях (просте середнє: свердловини згруповані,
     * тож ваги полігонів Вороного чи крігінг не додають інформації — рішення в docs/decisions.md);
     * місяць без жодного значення — NaN.
     */
    public static double[] regionMean(List<double[]> series) {
        int len = series.get(0).length;
        double[] out = new double[len];
        for (int k = 0; k < len; k++) {
            double s = 0;
            int n = 0;
            for (double[] x : series) {
                if (!Double.isNaN(x[k])) {
                    s += x[k];
                    n++;
                }
            }
            out[k] = n == 0 ? Double.NaN : s / n;
        }
        return out;
    }
}
