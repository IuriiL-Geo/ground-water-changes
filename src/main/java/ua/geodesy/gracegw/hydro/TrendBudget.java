package ua.geodesy.gracegw.hydro;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Бюджет похибок тренду GWSA (план, розд. 5): складники σᵢ і сумарна похибка σ = √Σσᵢ².
 * <p>
 * Складники вважаються незалежними. Це наближення: розкиди за центрами, моделями і фільтрами частково
 * перекриваються зі статистичною похибкою (шум GRACE є в усіх членах ансамблю), тож сума у квадратурі
 * дещо завищує σ. Таке завищення для перевірки гіпотез — у безпечний бік.
 */
public final class TrendBudget {

    /**
     * Квантиль стандартного нормального розподілу для двобічного рівня 95 %. Нормальне наближення, бо сума
     * містить систематичні складники, для яких розподіл Стьюдента не визначений.
     */
    public static final double Z95 = 1.96;

    /** Складники бюджету. */
    public enum Component {
        /** Похибка тренду середнього ансамблю з урахуванням AR(1) (шум GRACE і міжрічна мінливість). */
        STATISTICAL("статистична (AR(1))"),
        /** СКВ трендів за центрами обробки (CSR, JPL, GFZ). */
        CENTRES("центри обробки"),
        /** СКВ трендів за моделями суші (SM + SWE + CWS). */
        LAND_MODELS("моделі суші"),
        /** СКВ трендів за фільтрами (DDK3, DDK2, Гаус 300 км). */
        FILTER("фільтр"),
        /** Невизначеність коефіцієнта підсилення: СКВ k за моделями × тренд TWSA. */
        GAIN("коефіцієнт підсилення"),
        /** Залишковий витік після множення на k (Landerer &amp; Swenson, 2012). */
        LEAKAGE("залишковий витік"),
        /** Поправка GIA (уся величина її тренду над регіоном). */
        GIA("GIA"),
        /** Розмах трендів за наборами чисел Лява. */
        LOVE("числа Лява"),
        /** Поверхневі води: різниця способів віднімання SWS. */
        SURFACE_WATER("поверхневі води");

        private final String title;

        Component(String title) {
            this.title = title;
        }

        /** Назва українською. */
        public String title() {
            return title;
        }
    }

    private final double trend;
    private final Map<Component, Double> sigma;

    /**
     * @param trend оцінка тренду, мм/рік
     * @param sigma складники, мм/рік (відсутні вважаються нульовими)
     */
    public TrendBudget(double trend, Map<Component, Double> sigma) {
        EnumMap<Component, Double> m = new EnumMap<>(Component.class);
        for (Map.Entry<Component, Double> e : sigma.entrySet()) {
            double v = e.getValue();
            if (!(v >= 0) || Double.isInfinite(v)) {
                throw new IllegalArgumentException("складник " + e.getKey() + " має бути скінченним і ≥ 0: " + v);
            }
            m.put(e.getKey(), v);
        }
        this.trend = trend;
        this.sigma = Collections.unmodifiableMap(m);
    }

    public double trend() {
        return trend;
    }

    /** Складник або 0. */
    public double sigma(Component c) {
        return sigma.getOrDefault(c, 0.0);
    }

    /** Сумарна похибка √Σσᵢ². */
    public double total() {
        double s = 0;
        for (double v : sigma.values()) {
            s += v * v;
        }
        return Math.sqrt(s);
    }

    /** Частка дисперсії складника σᵢ²/σ² (0, якщо σ = 0). */
    public double share(Component c) {
        double t = total();
        return t > 0 ? sigma(c) * sigma(c) / (t * t) : 0.0;
    }

    /** Півширина інтервалу 95 %: 1,96σ. */
    public double halfWidth95() {
        return Z95 * total();
    }

    /** Чи відрізняється тренд від нуля на рівні 95 % (|b| &gt; 1,96σ). */
    public boolean significant() {
        return Math.abs(trend) > halfWidth95();
    }

    /** Вибіркове СКВ (знаменник n − 1); для одного значення — 0. */
    public static double std(double[] x) {
        if (x.length < 2) {
            return 0.0;
        }
        double m = 0;
        for (double v : x) {
            m += v / x.length;
        }
        double s = 0;
        for (double v : x) {
            s += (v - m) * (v - m);
        }
        return Math.sqrt(s / (x.length - 1));
    }
}
