package ua.geodesy.gracegw.filter;

import static ua.geodesy.gracegw.filter.FilterConstants.DESTRIPE_DECAY_ORDER;
import static ua.geodesy.gracegw.filter.FilterConstants.DESTRIPE_HALF_WIDTH_SCALE;
import static ua.geodesy.gracegw.filter.FilterConstants.DESTRIPE_MIN_HALF_WIDTH;
import static ua.geodesy.gracegw.filter.FilterConstants.DESTRIPE_POLYNOMIAL_DEGREE;
import static ua.geodesy.gracegw.filter.FilterConstants.DESTRIPE_START_ORDER;

import java.util.HashMap;
import java.util.Map;
import org.hipparchus.linear.MatrixUtils;
import org.hipparchus.linear.QRDecomposition;
import org.hipparchus.linear.RealMatrix;
import ua.geodesy.gracegw.sh.ShCoefficients;

/**
 * Декореляція смугастих похибок (Swenson &amp; Wahr, 2006 [перевірити рівняння]).
 *
 * <p>Смуги «північ — південь» відповідають кореляції коефіцієнтів однакового порядку m і однакової
 * парності степеня n. Для кожного m ≥ m₀ і окремо для парних і непарних n коефіцієнти C̄nm (S̄nm)
 * згладжуються ковзним поліномом степеня p за n у вікні з 2h+1 сусідніх коефіцієнтів цієї парності,
 * і згладжене значення віднімається:
 * <pre>
 *   C̄′nm = C̄nm − Ĉnm,   Ĉnm — значення в центрі вікна полінома, підібраного МНК;
 *   h(m) = max(round(H·e^(−m/K)), h_min)   (ширина вікна 2h+1 ≈ A·e^(−m/K) + 1, A = 2H).
 * </pre>
 * Для перших і останніх h коефіцієнтів ряду беруть значення полінома крайнього вікна. Якщо в ряду менше
 * точок, ніж у вікні, — див. {@link ShortSeries}. Порядки m &lt; m₀ не змінюються.
 *
 * <p>Схема і типові параметри (H = 15, K = 10, h_min = 2, p = 2, m₀ = 5, округлення до найближчого
 * цілого, короткі ряди обнуляються) збігаються з функцією {@code destripe_harmonics} пакета gravity-toolkit
 * (коміт 4eb733df); збіг перевірено на еталоні (scripts/check/destripe_reference.sh,
 * DestripingFilterTest). Параметри Swenson &amp; Wahr (2006) звірити за PDF.
 */
public final class DestripingFilter {

    /** Що робити з рядом однієї парності, коротшим за вікно. */
    public enum ShortSeries {
        /** Обнулити (поведінка gravity-toolkit за NARROW = False: згладжене = вихідне, різниця = 0). */
        ZERO,
        /** Залишити без змін. */
        KEEP
    }

    private final double halfWidthScale;
    private final double decayOrder;
    private final int minHalfWidth;
    private final int degree;
    private final int startOrder;
    private final ShortSeries shortSeries;
    /** Матриці проєкції (hat matrix) МНК для вікна півширини h: рядок j — ваги згладженого значення в точці j. */
    private final Map<Integer, double[][]> hats = new HashMap<>();

    /**
     * @param halfWidthScale H — півширина вікна для m = 0
     * @param decayOrder K — масштаб спадання півширини з порядком m
     * @param minHalfWidth найменша півширина h_min; 2·h_min має бути більше за p
     * @param degree степінь полінома p ≥ 0
     * @param startOrder перший порядок m₀ ≥ 0, з якого застосовується фільтр
     * @param shortSeries дія для ряду, коротшого за вікно
     */
    public DestripingFilter(double halfWidthScale, double decayOrder, int minHalfWidth, int degree, int startOrder,
                            ShortSeries shortSeries) {
        if (!(halfWidthScale >= 0) || !(decayOrder > 0) || degree < 0 || 2 * minHalfWidth <= degree
                || startOrder < 0 || shortSeries == null) {
            throw new IllegalArgumentException("Некоректні параметри декореляції: H = " + halfWidthScale + ", K = "
                    + decayOrder + ", h_min = " + minHalfWidth + ", p = " + degree + ", m₀ = " + startOrder);
        }
        this.halfWidthScale = halfWidthScale;
        this.decayOrder = decayOrder;
        this.minHalfWidth = minHalfWidth;
        this.degree = degree;
        this.startOrder = startOrder;
        this.shortSeries = shortSeries;
    }

    /** Типові параметри Swenson &amp; Wahr (2006) у реалізації gravity-toolkit. */
    public static DestripingFilter swensonWahr2006() {
        return new DestripingFilter(DESTRIPE_HALF_WIDTH_SCALE, DESTRIPE_DECAY_ORDER, DESTRIPE_MIN_HALF_WIDTH,
                DESTRIPE_POLYNOMIAL_DEGREE, DESTRIPE_START_ORDER, ShortSeries.ZERO);
    }

    /** Півширина вікна h(m) = max(round(H·e^(−m/K)), h_min); округлення половин — до парного (як numpy.around). */
    public int halfWidth(int m) {
        int h = (int) Math.rint(halfWidthScale * Math.exp(-m / decayOrder));
        return Math.max(h, minHalfWidth);
    }

    /** Перший порядок m₀, який фільтрується. */
    public int startOrder() {
        return startOrder;
    }

    /**
     * Відфільтровані коефіцієнти (вхід не змінюється).
     *
     * @param x коефіцієнти (аномалії відносно середнього поля)
     * @return нові коефіцієнти того самого степеня
     */
    public ShCoefficients apply(ShCoefficients x) {
        ShCoefficients y = x.copy();
        int nmax = x.maxDegree();
        for (int m = startOrder; m <= nmax; m++) {
            int h = halfWidth(m);
            for (int parity = 0; parity < 2; parity++) {
                int first = m + ((m + parity) % 2 == 0 ? 0 : 1); // перший степінь n ≥ m потрібної парності
                if (first > nmax) {
                    continue;
                }
                int count = (nmax - first) / 2 + 1;
                double[] c = new double[count];
                double[] s = new double[count];
                for (int i = 0; i < count; i++) {
                    c[i] = x.c(first + 2 * i, m);
                    s[i] = x.s(first + 2 * i, m);
                }
                double[] cs = smooth(c, h);
                double[] ss = smooth(s, h);
                for (int i = 0; i < count; i++) {
                    int n = first + 2 * i;
                    y.setC(n, m, c[i] - cs[i]);
                    if (m > 0) {
                        y.setS(n, m, s[i] - ss[i]);
                    }
                }
            }
        }
        return y;
    }

    /** Згладжений ряд: ковзний поліном у вікні 2h+1; краї — з крайніх вікон. */
    private double[] smooth(double[] v, int h) {
        int count = v.length;
        int width = 2 * h + 1;
        if (count < width) {
            return shortSeries == ShortSeries.ZERO ? v.clone() : new double[count];
        }
        double[][] hat = hat(h);
        double[] out = new double[count];
        for (int centre = h; centre <= count - 1 - h; centre++) {
            out[centre] = fitted(hat[h], v, centre - h);
            if (centre == h) {
                for (int j = 0; j < h; j++) {
                    out[j] = fitted(hat[j], v, 0);
                }
            }
            if (centre == count - 1 - h) {
                for (int j = h + 1; j < width; j++) {
                    out[centre - h + j] = fitted(hat[j], v, centre - h);
                }
            }
        }
        return out;
    }

    private static double fitted(double[] row, double[] v, int offset) {
        double sum = 0;
        for (int k = 0; k < row.length; k++) {
            sum += row[k] * v[offset + k];
        }
        return sum;
    }

    /** H = X (XᵀX)⁻¹ Xᵀ для X[i][k] = (i − h)^k, i = 0…2h, k = 0…p; обчислюється через QR (стійко). */
    private synchronized double[][] hat(int h) {
        return hats.computeIfAbsent(h, key -> {
            int width = 2 * key + 1;
            double[][] design = new double[width][degree + 1];
            for (int i = 0; i < width; i++) {
                for (int k = 0; k <= degree; k++) {
                    design[i][k] = Math.pow(i - key, k);
                }
            }
            RealMatrix xm = MatrixUtils.createRealMatrix(design);
            RealMatrix q = new QRDecomposition(xm).getQ().getSubMatrix(0, width - 1, 0, degree);
            return q.multiplyTransposed(q).getData();
        });
    }
}
