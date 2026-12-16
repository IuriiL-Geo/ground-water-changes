package ua.geodesy.gracegw.sh;

/**
 * Повністю нормовані приєднані функції Лежандра P̄nm(cos θ), 0 ≤ m ≤ n ≤ N (нормування 4π:
 * ∫₋₁¹ P̄nm·P̄km dt = 2·(2 − δm0)·δnk).
 *
 * <p>Метод: стандартна рекурсія «вперед за стовпцями» (Holmes &amp; Featherstone, 2002,
 * рівн. 11–13 [номери перевірити]) з X-числами (Fukushima, 2012, J. Geod. 86:271–285).
 * Секторальні P̄mm ∝ sinᵐθ обчислюються в X-числах, тому не зникають (underflow) навіть
 * для N у тисячі (EIGEN-6C4, N = 2190) і біля полюсів. Стовпець m ведеться в X-числах,
 * доки два останні значення не потраплять у звичайний діапазон, далі — у double.
 * Значення, справді менші за найменше число double, повертаються як 0.
 *
 * <p>Пам'ять: два трикутні масиви коефіцієнтів, 16·(N+1)(N+2)/2 байт
 * (≈ 38 МБ при N = 2190).
 *
 * <p>Індексація результатів: {@link #index(int, int)} = n(n+1)/2 + m.
 * Об'єкт незмінний після створення і безпечний для використання з кількох потоків.
 */
public final class NormalizedLegendre {

    private final int maxDegree;
    /** Секторальні множники: P̄mm = sectoral[m]·sin θ·P̄m−1,m−1. */
    private final double[] sectoral;
    /** Перші піддіагональні множники: P̄m+1,m = subdiagonal[m]·cos θ·P̄mm. */
    private final double[] subdiagonal;
    /** aₙₘ у трикутному порядку. */
    private final double[] a;
    /** bₙₘ у трикутному порядку. */
    private final double[] b;

    /**
     * @param maxDegree найбільший степінь N ≥ 0
     */
    public NormalizedLegendre(int maxDegree) {
        if (maxDegree < 0) {
            throw new IllegalArgumentException("Степінь має бути ≥ 0: " + maxDegree);
        }
        this.maxDegree = maxDegree;
        sectoral = new double[maxDegree + 1];
        subdiagonal = new double[maxDegree + 1];
        a = new double[size(maxDegree)];
        b = new double[size(maxDegree)];

        // P̄11 = √3·sin θ; P̄mm = √((2m+1)/(2m))·sin θ·P̄m−1,m−1, m ≥ 2
        // (Holmes & Featherstone, 2002, рівн. 13 [перевірити]).
        if (maxDegree >= 1) {
            sectoral[1] = Math.sqrt(3.0);
        }
        for (int m = 2; m <= maxDegree; m++) {
            sectoral[m] = Math.sqrt((2.0 * m + 1.0) / (2.0 * m));
        }
        // P̄m+1,m = √(2m+3)·cos θ·P̄mm (Holmes & Featherstone, 2002, рівн. 12 [перевірити]).
        for (int m = 0; m < maxDegree; m++) {
            subdiagonal[m] = Math.sqrt(2.0 * m + 3.0);
        }
        // P̄nm = aₙₘ·cos θ·P̄n−1,m − bₙₘ·P̄n−2,m, n ≥ m + 2
        // aₙₘ = √((2n−1)(2n+1)/((n−m)(n+m))),
        // bₙₘ = √((2n+1)(n+m−1)(n−m−1)/((n−m)(n+m)(2n−3)))
        // (Holmes & Featherstone, 2002, рівн. 11 [перевірити]). Арифметика в double — без
        // переповнення int для великих n.
        for (int n = 2; n <= maxDegree; n++) {
            double dn = n;
            for (int m = 0; m <= n - 2; m++) {
                double dm = m;
                double nmm = dn - dm;
                double npm = dn + dm;
                int idx = index(n, m);
                a[idx] = Math.sqrt((2.0 * dn - 1.0) * (2.0 * dn + 1.0) / (nmm * npm));
                b[idx] = Math.sqrt((2.0 * dn + 1.0) * (npm - 1.0) * (nmm - 1.0)
                        / (nmm * npm * (2.0 * dn - 3.0)));
            }
        }
    }

    /** Найбільший степінь N. */
    public int maxDegree() {
        return maxDegree;
    }

    /** Положення P̄nm у трикутному масиві: n(n+1)/2 + m. */
    public static int index(int n, int m) {
        return n * (n + 1) / 2 + m;
    }

    /** Довжина трикутного масиву для степеня N: (N+1)(N+2)/2. */
    public static int size(int maxDegree) {
        return (maxDegree + 1) * (maxDegree + 2) / 2;
    }

    /**
     * Усі P̄nm(cos θ), n ≤ N.
     *
     * @param theta коширота θ, рад
     * @return новий масив довжиною {@link #size(int)}, індексація {@link #index(int, int)}
     */
    public double[] compute(double theta) {
        double[] out = new double[size(maxDegree)];
        compute(Math.cos(theta), Math.sin(theta), out);
        return out;
    }

    /**
     * Усі P̄nm(t), n ≤ N. cos θ і sin θ задаються окремо, щоб не втрачати точність
     * sin θ = √(1 − t²) біля полюсів.
     *
     * @param cosTheta t = cos θ
     * @param sinTheta u = sin θ ≥ 0
     * @param out масив довжиною {@link #size(int)}
     */
    public void compute(double cosTheta, double sinTheta, double[] out) {
        if (out.length != size(maxDegree)) {
            throw new IllegalArgumentException("Довжина масиву має бути " + size(maxDegree) + ", а не " + out.length);
        }
        XNumber pmm = new XNumber();
        pmm.set(1.0, 0); // P̄00 = 1
        column(0, cosTheta, pmm, out, true);
        for (int m = 1; m <= maxDegree; m++) {
            pmm.multiply(sectoral[m] * sinTheta);
            column(m, cosTheta, pmm, out, true);
        }
    }

    /**
     * Один стовпець P̄nm(t), n = m…N, для фіксованого порядку m.
     *
     * @param m порядок, 0 ≤ m ≤ N
     * @param cosTheta t = cos θ
     * @param sinTheta u = sin θ ≥ 0
     * @param out масив довжиною N + 1; out[n] = P̄nm для n ≥ m, out[n] = 0 для n &lt; m
     */
    public void computeOrder(int m, double cosTheta, double sinTheta, double[] out) {
        if (m < 0 || m > maxDegree) {
            throw new IllegalArgumentException("Порядок має бути в [0, " + maxDegree + "]: " + m);
        }
        if (out.length != maxDegree + 1) {
            throw new IllegalArgumentException("Довжина масиву має бути " + (maxDegree + 1) + ", а не " + out.length);
        }
        XNumber pmm = new XNumber();
        pmm.set(1.0, 0);
        for (int j = 1; j <= m; j++) {
            pmm.multiply(sectoral[j] * sinTheta);
        }
        java.util.Arrays.fill(out, 0, m, 0.0);
        column(m, cosTheta, pmm, out, false);
    }

    /**
     * Рекурсія за n для фіксованого m, починаючи від секторального P̄mm (у X-числах).
     * Записує в out за трикутним індексом (triangular = true) або за n.
     */
    private void column(int m, double t, XNumber pmm, double[] out, boolean triangular) {
        out[triangular ? index(m, m) : m] = pmm.toDouble();
        if (m == maxDegree) {
            return;
        }
        XNumber p2 = new XNumber();
        XNumber p1 = new XNumber();
        p2.copyFrom(pmm);
        p1.copyFrom(pmm);
        p1.multiply(subdiagonal[m] * t);
        out[triangular ? index(m + 1, m) : m + 1] = p1.toDouble();

        int n = m + 2;
        // Фаза X-чисел: доки хоч одне з двох попередніх значень поза звичайним діапазоном.
        XNumber p0 = new XNumber();
        while (n <= maxDegree && (p1.e != 0 || p2.e != 0)) {
            int idx = index(n, m);
            XNumber.linearCombination(a[idx] * t, p1, -b[idx], p2, p0);
            out[triangular ? idx : n] = p0.toDouble();
            XNumber tmp = p2;
            p2 = p1;
            p1 = p0;
            p0 = tmp;
            n++;
        }
        // Фаза double: значення вже не можуть зникнути (Fukushima, 2012).
        double q1 = p1.toDouble();
        double q2 = p2.toDouble();
        for (; n <= maxDegree; n++) {
            int idx = index(n, m);
            double q0 = a[idx] * t * q1 - b[idx] * q2;
            out[triangular ? idx : n] = q0;
            q2 = q1;
            q1 = q0;
        }
    }
}
