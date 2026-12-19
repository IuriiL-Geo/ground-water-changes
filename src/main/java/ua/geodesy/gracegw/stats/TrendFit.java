package ua.geodesy.gracegw.stats;

/**
 * Лінійний тренд місячного ряду разом із річною і піврічною гармоніками (план, розд. 4, крок 7) і похибка
 * тренду з урахуванням автокореляції залишків за моделлю AR(1) (план, розд. 5).
 * <p>
 * Модель і МНК — {@link HarmonicFit} (без ваг і стрибків):
 * y(t) = a + b·(t − t₀) + Σₖ [cₖ cos(2πk t) + sₖ sin(2πk t)], k = 1, 2; t₀ — середина вікна.
 * Формальна похибка σ_білий = σ̂₀·√[(AᵀA)⁻¹]_bb відповідає некорельованим залишкам. Для AR(1) кількість
 * незалежних значень менша (Santer et al., 2000, J. Geophys. Res. 105(D6), 7337 [перевірити]):
 * <pre>
 *   n_eff = n·(1 − ρ₁)/(1 + ρ₁),     σ_AR = σ_білий·√[(n − p)/(n_eff − p)],
 * </pre>
 * де ρ₁ = Σ rᵢrᵢ₊₁ / Σ rᵢ² — автокореляція залишків із зсувом на один місяць (лише пари сусідніх місяців,
 * пари через пропуск не враховуються), p — кількість параметрів. Від'ємна ρ₁ похибку не зменшує (беруть 0).
 * Узагальнення множника (n − 2)/(n_eff − 2) Santer et al. на p параметрів перевіряє тест Монте-Карло
 * ({@code TrendFitTest}).
 */
public final class TrendFit {

    /** Кількість параметрів: зсув, тренд, по два для річної і піврічної гармонік. */
    static final int PARAMETERS = 6;
    /**
     * Найменша кількість місяців ряду: два повні роки, щоб тренд відокремлювався від річної гармоніки.
     */
    static final int MIN_MONTHS = 24;
    /** Місяць у роках. */
    private static final double MONTH_YEARS = 1.0 / 12.0;
    /**
     * Найбільший крок між сусідніми значеннями пари для ρ₁, місяців: середини сусідніх місяців
     * розділяє 0,92–1,02 місяця (десятковий рік середини інтервалу), через пропуск — не менше двох.
     */
    private static final double MAX_LAG_ONE_STEP_MONTHS = 1.5;

    private TrendFit() {
    }

    /**
     * Результат.
     *
     * @param trend тренд b, одиниці ряду за рік
     * @param sigma похибка тренду з урахуванням AR(1)
     * @param sigmaWhite формальна похибка для некорельованих залишків
     * @param rho1 автокореляція залишків зі зсувом на місяць (як оцінено, може бути від'ємною)
     * @param n кількість значень у вікні
     * @param nEff ефективна кількість значень
     * @param pairs кількість пар сусідніх місяців, за якими оцінено ρ₁
     * @param tRef опорна епоха (середина вікна за даними)
     * @param annualAmplitude амплітуда річної гармоніки
     * @param residualRms СКВ залишків
     */
    public record Result(double trend, double sigma, double sigmaWhite, double rho1, int n, double nEff, int pairs,
            double tRef, double annualAmplitude, double residualRms) {
    }

    /**
     * Оцінює тренд у вікні [t0, t1).
     *
     * @param t епохи, десятковий рік (за зростанням)
     * @param y значення; NaN — пропуск
     * @throws IllegalArgumentException якщо у вікні менше {@link #MIN_MONTHS} значень
     */
    public static Result fit(double[] t, double[] y, double t0, double t1) {
        if (t.length != y.length) {
            throw new IllegalArgumentException("довжини t і y різні");
        }
        int n = 0;
        double tMin = Double.POSITIVE_INFINITY;
        double tMax = Double.NEGATIVE_INFINITY;
        double[] yy = new double[y.length];
        for (int i = 0; i < y.length; i++) {
            boolean in = t[i] >= t0 && t[i] < t1 && !Double.isNaN(y[i]);
            yy[i] = in ? y[i] : Double.NaN;
            if (in) {
                n++;
                tMin = Math.min(tMin, t[i]);
                tMax = Math.max(tMax, t[i]);
            }
        }
        if (n < MIN_MONTHS) {
            throw new IllegalArgumentException("у вікні " + n + " значень, потрібно не менше " + MIN_MONTHS);
        }
        double tRef = 0.5 * (tMin + tMax);
        HarmonicFit.Result h = HarmonicFit.fit(t, yy, null, tRef, true, new double[0]);
        double[] model = h.model(t);

        // ρ₁ залишків: чисельник — лише пари сусідніх місяців, знаменник — усі залишки.
        double num = 0;
        double den = 0;
        int pairs = 0;
        int prev = -1;
        for (int i = 0; i < t.length; i++) {
            if (Double.isNaN(yy[i])) {
                continue;
            }
            double r = yy[i] - model[i];
            den += r * r;
            if (prev >= 0 && t[i] - t[prev] < MAX_LAG_ONE_STEP_MONTHS * MONTH_YEARS) {
                num += r * (yy[prev] - model[prev]);
                pairs++;
            }
            prev = i;
        }
        double rho1 = den > 0 ? num / den : 0.0;
        double rho = Math.max(0.0, rho1);
        // Santer et al. (2000) [перевірити]: n_eff = n(1 − ρ₁)/(1 + ρ₁).
        double nEff = n * (1 - rho) / (1 + rho);
        double sigma = nEff > PARAMETERS
                ? h.trendSigma() * Math.sqrt((n - PARAMETERS) / (nEff - PARAMETERS))
                : Double.POSITIVE_INFINITY;
        return new Result(h.trend(), sigma, h.trendSigma(), rho1, n, nEff, pairs, tRef, h.annual().amplitude(),
                Math.sqrt(den / n));
    }
}
