package ua.geodesy.gracegw.corr;

import java.util.ArrayList;
import java.util.List;
import ua.geodesy.gracegw.sh.ShCoefficients;

/**
 * Середнє поле за опорний період і аномалії ΔC̄nm = C̄nm − ⟨C̄nm⟩, ΔS̄nm = S̄nm − ⟨S̄nm⟩ (Wahr et al., 1998,
 * розд. 2). Середнє рахується окремо для кожного центру й продукту: статичні поля центрів різняться
 * (зокрема приливною системою C̄20 до заміни), а в межах центру різниця зникає.
 */
public final class MeanField {

    private MeanField() {
    }

    /**
     * Просте середнє коефіцієнтів місяців, середина яких належить опорному періоду.
     *
     * @param coefficients коефіцієнти місяців одного степеня
     * @param midYears середини інтервалів, десяткові роки
     * @throws IllegalArgumentException якщо в періоді немає жодного місяця
     */
    public static ShCoefficients of(List<ShCoefficients> coefficients, double[] midYears, ReferencePeriod ref) {
        if (coefficients.size() != midYears.length || coefficients.isEmpty()) {
            throw new IllegalArgumentException("Кількість коефіцієнтів і моментів має збігатися і бути > 0");
        }
        int nmax = coefficients.get(0).maxDegree();
        ShCoefficients sum = new ShCoefficients(nmax);
        int count = 0;
        for (int k = 0; k < midYears.length; k++) {
            if (!ref.contains(midYears[k])) {
                continue;
            }
            ShCoefficients c = coefficients.get(k);
            if (c.maxDegree() != nmax) {
                throw new IllegalArgumentException("Різні степені: " + c.maxDegree() + " і " + nmax);
            }
            for (int n = 0; n <= nmax; n++) {
                for (int m = 0; m <= n; m++) {
                    sum.setC(n, m, sum.c(n, m) + c.c(n, m));
                    if (m > 0) {
                        sum.setS(n, m, sum.s(n, m) + c.s(n, m));
                    }
                }
            }
            count++;
        }
        if (count == 0) {
            throw new IllegalArgumentException("В опорному періоді " + ref + " немає жодного місяця");
        }
        for (int n = 0; n <= nmax; n++) {
            for (int m = 0; m <= n; m++) {
                sum.setC(n, m, sum.c(n, m) / count);
                if (m > 0) {
                    sum.setS(n, m, sum.s(n, m) / count);
                }
            }
        }
        return sum;
    }

    /** Аномалії відносно середнього поля (нові об'єкти). */
    public static List<ShCoefficients> anomalies(List<ShCoefficients> coefficients, ShCoefficients mean) {
        List<ShCoefficients> out = new ArrayList<>(coefficients.size());
        for (ShCoefficients c : coefficients) {
            out.add(subtract(c, mean, 1.0));
        }
        return out;
    }

    /** x − s·y для коефіцієнтів однакового степеня. */
    static ShCoefficients subtract(ShCoefficients x, ShCoefficients y, double s) {
        int nmax = x.maxDegree();
        if (y.maxDegree() != nmax) {
            throw new IllegalArgumentException("Різні степені: " + nmax + " і " + y.maxDegree());
        }
        ShCoefficients out = x.copy();
        for (int n = 0; n <= nmax; n++) {
            for (int m = 0; m <= n; m++) {
                out.setC(n, m, x.c(n, m) - s * y.c(n, m));
                if (m > 0) {
                    out.setS(n, m, x.s(n, m) - s * y.s(n, m));
                }
            }
        }
        return out;
    }
}
