package ua.geodesy.gracegw.gnss;

import ua.geodesy.gracegw.corr.LoadFactors;
import ua.geodesy.gracegw.corr.LoveNumbers;
import ua.geodesy.gracegw.sh.ShCoefficients;
import ua.geodesy.gracegw.sh.ShSynthesis;

/**
 * Пружне вертикальне зміщення станцій від поверхневого навантаження, заданого аномаліями коефіцієнтів Стокса
 * (GRACE/GRACE-FO після поправок і фільтра або GAC без фільтра):
 * <pre>
 *   Δr(θ, λ) = a Σₙ h′ₙ/(1+k′ₙ) βₙ Σₘ P̄nm(cos θ)[ΔC̄nm cos mλ + ΔS̄nm sin mλ]
 * </pre>
 * (Davis et al., 2004, GRL 31 [рівн. перевірити]; van Dam et al., 2007, JGR 112, рівн. 1 [перевірити]),
 * βₙ — ваги фільтра (без фільтра — 1). Вхідні числа Лява — у системі центра фігури CF (Blewitt, 2003); степінь 1
 * зміщення можна перевести в іншу систему ({@link #weights(LoveNumbers, double, double[], int, LoveNumbers.Frame)}).
 * Для рядів NGL IGS20 типовою є система CM (docs/decisions.md, 18.12.2026). Степінь 0 внеску не дає (h′0 немає;
 * маса зберігається), степінь 1 — так.
 */
public final class LoadPrediction {

    private LoadPrediction() {
    }

    /**
     * Ваги синтезу uₙ·βₙ, мм на одиницю коефіцієнта, n = 0…nmax.
     *
     * @param love числа Лява (система CF)
     * @param a велика піввісь із заголовка файлів, м
     * @param beta ваги фільтра βₙ (довжина ≥ nmax + 1) або null — без фільтра
     */
    public static double[] weights(LoveNumbers love, double a, double[] beta, int nmax) {
        double[] u = LoadFactors.displacementMillimetres(love, a);
        if (nmax >= u.length) {
            throw new IllegalArgumentException("Чисел Лява до степеня " + (u.length - 1) + ", потрібно " + nmax);
        }
        double[] w = new double[nmax + 1];
        for (int n = 0; n <= nmax; n++) {
            w[n] = u[n] * (beta == null ? 1.0 : beta[n]);
        }
        return w;
    }

    /**
     * Ваги синтезу зміщення відносно системи {@code frame} (Blewitt, 2003, JGR 108, розд. 4 [перевірити]):
     * степінь 1 — uₙ = a·h′1(frame)/(1 + k′1(CF)), бо коефіцієнти степеня 1 (TN-13, GAC) переводяться в
     * навантаження з k′1 системи CF (TN-13: k1 = 0,0262, Martens et al., 2019); для CM h′1 = h′1(CE) − 1,
     * k′1(CM) = −1 у знаменник не входить. Степені n ≥ 2 від системи не залежать.
     *
     * @param love числа Лява в системі CF
     */
    public static double[] weights(LoveNumbers love, double a, double[] beta, int nmax, LoveNumbers.Frame frame) {
        if (love.frame() != LoveNumbers.Frame.CF) {
            throw new IllegalArgumentException("Числа Лява мають бути в системі CF, а не " + love.frame());
        }
        double[] w = weights(love, a, beta, nmax);
        if (nmax >= 1) {
            double h1 = love.inFrame(frame).h(1);
            w[1] = a * h1 / (1.0 + love.k(1)) * GnssConstants.MM_PER_M * (beta == null ? 1.0 : beta[1]);
        }
        return w;
    }

    /**
     * Зміщення в точках, мм.
     *
     * @param x аномалії коефіцієнтів (степінь синтезу — менший з x.maxDegree() і weights.length − 1)
     * @param weights ваги з {@link #weights}
     */
    public static double[] at(ShCoefficients x, double[] weights, double[] latDeg, double[] lonDeg) {
        ShCoefficients y = x;
        int nmax = weights.length - 1;
        if (x.maxDegree() > nmax) {
            y = new ShCoefficients(nmax);
            for (int n = 0; n <= nmax; n++) {
                for (int m = 0; m <= n; m++) {
                    y.setC(n, m, x.c(n, m));
                    y.setS(n, m, x.s(n, m));
                }
            }
        }
        return ShSynthesis.points(y, weights, latDeg, lonDeg);
    }
}
