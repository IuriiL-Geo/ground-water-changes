package ua.geodesy.gracegw.stats;

import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hipparchus.distribution.continuous.TDistribution;

/**
 * Кореляція двох місячних рядів на спільній осі місяців (можливі пропуски, наприклад перерва між GRACE і
 * GRACE-FO). Пари з NaN пропускаються; зсуви в часі рахуються за календарем, а не за індексами масиву.
 */
public final class Correlation {

    /** Найменша ефективна кількість ступенів свободи, за якої ще обчислюється p-значення (t-тест: ν = n_eff − 2). */
    static final double MIN_EFFECTIVE_N = 3.0;

    /**
     * Коефіцієнт кореляції r, кількість пар n, ефективна кількість n_eff з урахуванням автокореляції і
     * двобічне p-значення t-тесту з n_eff − 2 ступенями свободи (NaN, якщо n_eff &lt; {@link #MIN_EFFECTIVE_N}).
     */
    public record Result(double r, int n, double effectiveN, double p) {
    }

    /** Найкраще запізнення (місяців; додатне — y запізнюється відносно x), його r і r для всіх запізнень −L…+L. */
    public record Lag(int lag, double r, double[] byLag) {
    }

    private Correlation() {
    }

    /**
     * Кореляція Пірсона з урахуванням автокореляції: n_eff = n·(1 − ρ_x ρ_y)/(1 + ρ_x ρ_y), де ρ —
     * коефіцієнти автокореляції з запізненням 1 місяць (Bartlett, 1935, J. R. Stat. Soc. 98(3); у формі
     * Afyouni et al., 2019, NeuroImage 199, рівн. 6 [перевірити], за умови нульової взаємної кореляції);
     * n_eff обмежено зверху значенням n. Значущість — t = r·[(n_eff − 2)/(1 − r²)]^½.
     *
     * @throws IllegalArgumentException якщо довжини різні
     */
    public static Result pearson(List<YearMonth> months, double[] x, double[] y) {
        check(months, x, y);
        Map<YearMonth, Integer> at = index(months);
        double r = pairs(months, at, x, y, 0);
        int n = count(x, y);
        double rhoX = pairs(months, at, x, x, 1);
        double rhoY = pairs(months, at, y, y, 1);
        double rr = Double.isNaN(rhoX) || Double.isNaN(rhoY) ? 0.0 : rhoX * rhoY;
        double nEff = Math.min(n, n * (1.0 - rr) / (1.0 + rr));
        double p = Double.NaN;
        if (nEff >= MIN_EFFECTIVE_N && Math.abs(r) < 1.0) {
            double dof = nEff - 2.0;
            double t = Math.abs(r) * Math.sqrt(dof / (1.0 - r * r));
            p = 2.0 * (1.0 - new TDistribution(dof).cumulativeProbability(t));
        } else if (Math.abs(r) == 1.0) {
            p = 0.0;
        }
        return new Result(r, n, nEff, p);
    }

    /**
     * Взаємна кореляція r(k) = corr[x(m), y(m + k)] для k = −L…+L місяців і запізнення з найбільшим r.
     *
     * @throws IllegalArgumentException якщо довжини різні або L &lt; 0
     */
    public static Lag bestLag(List<YearMonth> months, double[] x, double[] y, int maxLag) {
        check(months, x, y);
        if (maxLag < 0) {
            throw new IllegalArgumentException("Від'ємне найбільше запізнення " + maxLag);
        }
        Map<YearMonth, Integer> at = index(months);
        double[] byLag = new double[2 * maxLag + 1];
        int best = 0;
        double bestR = Double.NEGATIVE_INFINITY;
        for (int k = -maxLag; k <= maxLag; k++) {
            double r = pairs(months, at, x, y, k);
            byLag[k + maxLag] = r;
            if (!Double.isNaN(r) && r > bestR) {
                bestR = r;
                best = k;
            }
        }
        return new Lag(best, bestR == Double.NEGATIVE_INFINITY ? Double.NaN : bestR, byLag);
    }

    /** r Пірсона пар {x(m), y(m + shift)} за календарем; NaN, якщо пар менше двох або дисперсія нульова. */
    private static double pairs(List<YearMonth> months, Map<YearMonth, Integer> at, double[] x, double[] y,
                                int shift) {
        double sx = 0;
        double sy = 0;
        double sxx = 0;
        double syy = 0;
        double sxy = 0;
        int n = 0;
        for (int k = 0; k < months.size(); k++) {
            Integer j = at.get(months.get(k).plusMonths(shift));
            if (j == null || Double.isNaN(x[k]) || Double.isNaN(y[j])) {
                continue;
            }
            sx += x[k];
            sy += y[j];
            sxx += x[k] * x[k];
            syy += y[j] * y[j];
            sxy += x[k] * y[j];
            n++;
        }
        if (n < 2) {
            return Double.NaN;
        }
        double cov = sxy - sx * sy / n;
        double vx = sxx - sx * sx / n;
        double vy = syy - sy * sy / n;
        return vx <= 0 || vy <= 0 ? Double.NaN : Math.max(-1.0, Math.min(1.0, cov / Math.sqrt(vx * vy)));
    }

    private static int count(double[] x, double[] y) {
        int n = 0;
        for (int k = 0; k < x.length; k++) {
            if (!Double.isNaN(x[k]) && !Double.isNaN(y[k])) {
                n++;
            }
        }
        return n;
    }

    private static Map<YearMonth, Integer> index(List<YearMonth> months) {
        Map<YearMonth, Integer> at = new HashMap<>();
        for (int k = 0; k < months.size(); k++) {
            at.put(months.get(k), k);
        }
        return at;
    }

    private static void check(List<YearMonth> months, double[] x, double[] y) {
        if (x.length != y.length || months.size() != x.length) {
            throw new IllegalArgumentException("Різна довжина рядів: місяців " + months.size() + ", x "
                    + x.length + ", y " + y.length);
        }
    }
}
