package ua.geodesy.gracegw.filter;

import static ua.geodesy.gracegw.filter.FilterConstants.GAUSS_TAIL_EXTRA;
import static ua.geodesy.gracegw.filter.FilterConstants.GAUSS_TAIL_SCALE;

/**
 * Ваги ізотропного фільтра Гауса за степенем (Jekeli, 1981, розд. 3.2, звірено зі сканом звіту).
 *
 * <p>Ядро wG(ψ) = e^(−b(1−cos ψ)) (рівн. 59); власні значення оператора згладжування βₙ (рівн. 62)
 * задовольняють рекурсію (рівн. 63):
 * <pre>
 *   β₀ = 1,   β₁ = (1 + e^(−2b))/(1 − e^(−2b)) − 1/b,   βₙ₊₁ = −(2n+1)/b · βₙ + βₙ₋₁.
 * </pre>
 * Параметр b задаємо через радіус r — відстань, на якій ядро вдвічі менше, ніж у центрі:
 * e^(−b(1−cos(r/a))) = 1/2, тобто b = ln 2 / (1 − cos(r/a)) (Wahr et al., 1998, рівн. 32 [перевірити]).
 *
 * <p>Обчислення. Потрібний розв'язок рекурсії спадає (βₙ ≈ e^(−n(n+1)/(2b))), а другий розв'язок
 * зростає за модулем, тож пряма рекурсія нестійка: для r = 500 км відносна похибка β₈₄ сягає 10⁻³
 * (тест {@code agreesWithIntegralDefinition}). Тому застосовуємо ту саму рівн. 63 у зворотному напрямку
 * (алгоритм Міллера): відношення ρₙ = βₙ/βₙ₋₁ задовольняють ланцюговий дріб
 * 1/ρₙ = (2n+1)/b + ρₙ₊₁, який стійкий; починаємо з ρ = 0 при N₀ ≫ N, далі βₙ = ρₙ·βₙ₋₁ від β₀ = 1.
 * Обрізання ваг за порогом не потрібне; дуже малі ваги природно переходять у нуль (зникнення порядку).
 * Ваги нормовано так, що β₀ = 1; у синтезі EWH їх множать на fₙ з {@code corr.LoadFactors}.
 */
public final class GaussianFilter {

    private GaussianFilter() {
    }

    /**
     * Ваги β₀…β_N.
     *
     * @param radius радіус (півширина) ядра r, м; 0 — без згладжування (усі ваги 1)
     * @param a радіус сфери (велика піввісь із заголовка GSM), м
     * @param nmax найбільший степінь N ≥ 0
     * @return масив довжини N+1
     */
    public static double[] weights(double radius, double a, int nmax) {
        if (!(radius >= 0) || !(a > 0) || nmax < 0) {
            throw new IllegalArgumentException("Некоректні параметри фільтра Гауса: r = " + radius + ", a = " + a
                    + ", N = " + nmax);
        }
        double[] w = new double[nmax + 1];
        if (radius == 0) {
            java.util.Arrays.fill(w, 1.0);
            return w;
        }
        // b = ln2 / (1 − cos(r/a)); 1 − cos x = 2 sin²(x/2) — без втрати точності для малих x.
        double half = Math.sin(radius / a / 2);
        double b = Math.log(2) / (2 * half * half);
        int start = (int) Math.ceil(Math.sqrt((double) nmax * nmax + GAUSS_TAIL_SCALE * b)) + GAUSS_TAIL_EXTRA;
        // Зворотний хід: ρₙ = 1 / ((2n+1)/b + ρₙ₊₁), n = N₀ … 1 (Jekeli, 1981, рівн. 63, поділена на βₙ).
        double[] ratio = new double[nmax + 1];
        double rho = 0;
        for (int n = start; n >= 1; n--) {
            rho = 1 / ((2.0 * n + 1) / b + rho);
            if (n <= nmax) {
                ratio[n] = rho;
            }
        }
        w[0] = 1;
        for (int n = 1; n <= nmax; n++) {
            w[n] = w[n - 1] * ratio[n];
        }
        return w;
    }
}
