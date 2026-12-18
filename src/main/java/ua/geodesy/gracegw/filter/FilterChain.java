package ua.geodesy.gracegw.filter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import ua.geodesy.gracegw.sh.ShCoefficients;

/**
 * Ланцюжок фільтрації аномалій ΔC̄nm, ΔS̄nm: (1) декореляція смуг (Swenson &amp; Wahr, 2006), якщо задана;
 * (2) матриця DDK (Kusche et al., 2009), якщо задана; (3) ізотропний фільтр Гауса (Jekeli, 1981) — як ваги
 * за степенем у синтезі ({@link #degreeWeights}), які множать на множники EWH з {@code corr.LoadFactors}.
 *
 * @param name коротка назва для журналу й імен файлів (NONE, G300, DS+G300, DDK3 …)
 * @param destriping декореляція або null
 * @param ddk матриця DDK або null
 * @param gaussRadius радіус фільтра Гауса, м; 0 — без нього
 */
public record FilterChain(String name, DestripingFilter destriping, DdkMatrix ddk, double gaussRadius) {

    public FilterChain {
        if (name == null || name.isBlank() || !(gaussRadius >= 0)) {
            throw new IllegalArgumentException("Некоректний ланцюжок фільтрів: " + name + ", r = " + gaussRadius);
        }
    }

    /** Без фільтрації. */
    public static FilterChain none() {
        return new FilterChain("NONE", null, null, 0);
    }

    /** Лише фільтр Гауса радіуса r, м (назва «G» + км). */
    public static FilterChain gauss(double radius) {
        return new FilterChain("G" + km(radius), null, null, radius);
    }

    /** Декореляція і фільтр Гауса (r = 0 — лише декореляція, назва «DS»). */
    public static FilterChain destripedGauss(DestripingFilter destriping, double radius) {
        return new FilterChain(radius == 0 ? "DS" : "DS+G" + km(radius), destriping, null, radius);
    }

    /** Фільтр DDK рівня з каталогу матриць (scripts/download/ddk.sh). */
    public static FilterChain ddk(DdkFilter.Level level, Path dir) throws IOException {
        return new FilterChain(level.name(), null, DdkFilter.load(level, dir), 0);
    }

    private static String km(double radius) {
        if (!(radius >= 0)) {
            throw new IllegalArgumentException("Радіус має бути ≥ 0: " + radius);
        }
        return String.format(Locale.ROOT, "%.0f", radius / 1000);
    }

    /** Відфільтровані коефіцієнти (без ваг Гауса; вхід не змінюється). */
    public ShCoefficients apply(ShCoefficients x) {
        ShCoefficients y = destriping == null ? x.copy() : destriping.apply(x);
        return ddk == null ? y : ddk.apply(y);
    }

    /**
     * Ваги Гауса β₀…β_N (усі 1, якщо радіус 0).
     *
     * @param a велика піввісь із заголовка GSM, м
     * @param nmax найбільший степінь
     */
    public double[] degreeWeights(double a, int nmax) {
        return GaussianFilter.weights(gaussRadius, a, nmax);
    }
}
