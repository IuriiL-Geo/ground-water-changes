package ua.geodesy.gracegw.corr;

import static ua.geodesy.gracegw.PhysicalConstants.MILLIMETRES_PER_METRE;
import static ua.geodesy.gracegw.PhysicalConstants.RHO_EARTH;
import static ua.geodesy.gracegw.PhysicalConstants.RHO_WATER;

/**
 * Множники за степенем, що переводять аномалії повністю нормованих коефіцієнтів Стокса ΔC̄nm, ΔS̄nm у
 * поверхневі величини. Передаються в {@code ShSynthesis} як ваги wₙ (разом із вагами фільтра).
 */
public final class LoadFactors {

    private LoadFactors() {
    }

    /**
     * Еквівалентна водна товща, мм на одиницю коефіцієнта:
     * <pre>  fₙ = a·ρe/(3ρw) · (2n+1)/(1+k′ₙ)</pre>
     * (Wahr et al., 1998, J. Geophys. Res. 103(B12), рівн. 14 [перевірити]). Степінь 1 — у системі
     * відліку чисел Лява {@code love}.
     *
     * @param a велика піввісь із заголовка GSM, м
     */
    public static double[] ewhMillimetres(LoveNumbers love, double a) {
        checkRadius(a);
        int nmax = love.maxDegree();
        double scale = a * RHO_EARTH / (3.0 * RHO_WATER) * MILLIMETRES_PER_METRE;
        double[] f = new double[nmax + 1];
        for (int n = 0; n <= nmax; n++) {
            f[n] = scale * (2 * n + 1) / (1.0 + love.k(n));
        }
        return f;
    }

    /**
     * Вертикальне пружне зміщення поверхні, мм на одиницю коефіцієнта:
     * <pre>  uₙ = a·h′ₙ/(1+k′ₙ)</pre>
     * (Davis et al., 2004, рівн. [перевірити]; van Dam et al., 2007). Для n = 0 множник 0: ΔC̄00 = 0, бо
     * маса Землі разом із навантаженням зберігається, а h′0 у таблиці Wang et al. немає.
     *
     * @param a велика піввісь із заголовка GSM, м
     */
    public static double[] displacementMillimetres(LoveNumbers love, double a) {
        checkRadius(a);
        int nmax = love.maxDegree();
        double[] u = new double[nmax + 1];
        for (int n = 1; n <= nmax; n++) {
            u[n] = a * love.h(n) / (1.0 + love.k(n)) * MILLIMETRES_PER_METRE;
        }
        return u;
    }

    private static void checkRadius(double a) {
        if (!(a > 0) || !Double.isFinite(a)) {
            throw new IllegalArgumentException("Радіус має бути додатним: " + a);
        }
    }
}
