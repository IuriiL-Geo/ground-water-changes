package ua.geodesy.gracegw.sh;

/**
 * Повністю нормовані сферично-гармонічні коефіцієнти C̄nm, S̄nm, 0 ≤ m ≤ n ≤ N
 * (нормування 4π, як у {@link NormalizedLegendre}).
 *
 * <p>Зберігання — два трикутні масиви з індексом {@link NormalizedLegendre#index(int, int)}.
 * Клас змінний: поправки (заміна C̄20, C̄30, додавання степеня 1) змінюють окремі коефіцієнти.
 * Не безпечний для одночасного запису з кількох потоків.
 */
public final class ShCoefficients {

    private final int maxDegree;
    private final double[] c;
    private final double[] s;

    /**
     * Нульові коефіцієнти до степеня N.
     *
     * @param maxDegree найбільший степінь N ≥ 0
     */
    public ShCoefficients(int maxDegree) {
        if (maxDegree < 0) {
            throw new IllegalArgumentException("Степінь має бути ≥ 0: " + maxDegree);
        }
        this.maxDegree = maxDegree;
        c = new double[NormalizedLegendre.size(maxDegree)];
        s = new double[NormalizedLegendre.size(maxDegree)];
    }

    /** Найбільший степінь N. */
    public int maxDegree() {
        return maxDegree;
    }

    /** C̄nm. */
    public double c(int n, int m) {
        return c[checkedIndex(n, m)];
    }

    /** S̄nm (для m = 0 завжди 0). */
    public double s(int n, int m) {
        return s[checkedIndex(n, m)];
    }

    /** Записує C̄nm. */
    public void setC(int n, int m, double value) {
        c[checkedIndex(n, m)] = value;
    }

    /**
     * Записує S̄nm. Для m = 0 допускається лише 0: sin(0·λ) = 0, тож S̄n0 не впливає на поле,
     * а ненульове значення свідчить про помилку у вхідних даних.
     */
    public void setS(int n, int m, double value) {
        int k = checkedIndex(n, m);
        if (m == 0 && value != 0.0) {
            throw new IllegalArgumentException("S̄n0 має дорівнювати 0, n = " + n + ": " + value);
        }
        s[k] = value;
    }

    /** Незалежна копія. */
    public ShCoefficients copy() {
        ShCoefficients out = new ShCoefficients(maxDegree);
        System.arraycopy(c, 0, out.c, 0, c.length);
        System.arraycopy(s, 0, out.s, 0, s.length);
        return out;
    }

    /**
     * Степенева дисперсія σₙ² = Σₘ (C̄nm² + S̄nm²). Для повністю нормованих функцій
     * (1/4π)∫ f² dΩ = Σₙ σₙ² (рівність Парсеваля; Heiskanen &amp; Moritz, 1967, розд. 1-17 [перевірити]).
     */
    public double degreeVariance(int n) {
        checkedIndex(n, 0);
        double sum = 0.0;
        for (int m = 0; m <= n; m++) {
            int k = NormalizedLegendre.index(n, m);
            sum += c[k] * c[k] + s[k] * s[k];
        }
        return sum;
    }

    /** Трикутний масив C̄nm без копіювання — лише для обчислювальних класів пакета. */
    double[] cArray() {
        return c;
    }

    /** Трикутний масив S̄nm без копіювання — лише для обчислювальних класів пакета. */
    double[] sArray() {
        return s;
    }

    private int checkedIndex(int n, int m) {
        if (n < 0 || n > maxDegree || m < 0 || m > n) {
            throw new IllegalArgumentException(
                    "Потрібно 0 ≤ m ≤ n ≤ " + maxDegree + ", а задано n = " + n + ", m = " + m);
        }
        return NormalizedLegendre.index(n, m);
    }
}
