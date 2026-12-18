package ua.geodesy.gracegw.stats;

import java.util.Arrays;
import org.hipparchus.linear.Array2DRowRealMatrix;
import org.hipparchus.linear.ArrayRealVector;
import org.hipparchus.linear.LUDecomposition;
import org.hipparchus.linear.QRDecomposition;
import org.hipparchus.linear.RealMatrix;
import org.hipparchus.linear.RealVector;

/**
 * Зважений МНК для стандартної моделі рядів координат ГНСС (Nikolaidis, 2002, PhD thesis, UCSD, рівн. 3.1
 * [перевірити]; Bogusz &amp; Klos, 2016, GPS Solut. 20 [перевірити]):
 * <pre>
 *   y(t) = a + b·(t − t₀) + Σₖ [cₖ cos(2πk t) + sₖ sin(2πk t)] + Σⱼ dⱼ H(t − tⱼ),   k = 1 (річна), 2 (піврічна),
 * </pre>
 * H — функція Гевісайда (стрибок у епоху tⱼ). Ваги wᵢ = 1/σᵢ² (без σ — рівні). Розв'язок — QR-розкладом
 * зваженої матриці плану; коваріація — σ̂₀²(AᵀWA)⁻¹, σ̂₀² = rᵀWr/(n − p). Формальні похибки відповідають
 * білому шуму: для рядів ГНСС з шумом степеневого закону вони занижені (Bogusz &amp; Klos, 2016), тому
 * в порівняннях вони лише довідкові.
 * <p>
 * Гармоніка подається як A·cos(2πk(t − φ)): A = √(c² + s²), φ = atan2(s, c)/(2πk) — частка року першого
 * максимуму; у результаті φ переведено в доби від 1 січня (рік — 365,25 доби). Час — десятковий рік.
 */
public final class HarmonicFit {

    /** Юліанський рік, доби: перевід частки року в доби для фаз. */
    public static final double DAYS_PER_YEAR = 365.25;
    /** Номери гармонік: річна (k = 1) і піврічна (k = 2). */
    static final int ANNUAL = 1;
    static final int SEMIANNUAL = 2;
    /** Параметри без стрибків і гармонік: зсув і тренд. */
    private static final int BASE_PARAMETERS = 2;

    private HarmonicFit() {
    }

    /**
     * Гармоніка A·cos(2πk(t − φ)) з формальними похибками.
     *
     * @param cos коефіцієнт при cos(2πk t)
     * @param sin коефіцієнт при sin(2πk t)
     * @param phaseDays доба року першого максимуму, [0, 365,25/k)
     */
    public record Harmonic(double cos, double sin, double amplitude, double amplitudeSigma, double phaseDays,
            double phaseSigmaDays, int k) {

        /** Значення гармоніки в епоху t. */
        public double at(double t) {
            double w = 2 * Math.PI * k * t;
            return cos * Math.cos(w) + sin * Math.sin(w);
        }
    }

    /**
     * Результат оцінювання.
     *
     * @param tRef опорна епоха тренду t₀
     * @param semiannual піврічна гармоніка або null, якщо її не оцінювали
     * @param steps величини стрибків у порядку заданих епох; NaN — стрибок поза рядом (не оцінювався)
     * @param stepEpochs епохи стрибків, як задано
     * @param wrms зважене СКВ залишків
     * @param used кількість використаних значень (без NaN)
     */
    public record Result(double tRef, double offset, double trend, double trendSigma, Harmonic annual,
            Harmonic semiannual, double[] steps, double[] stepEpochs, double wrms, int used) {

        /** Повна модель (зсув, тренд, гармоніки, стрибки) в епохи t. */
        public double[] model(double[] t) {
            double[] m = new double[t.length];
            for (int i = 0; i < t.length; i++) {
                m[i] = offset + trend * (t[i] - tRef) + seasonal(t[i]) + stepsAt(t[i]);
            }
            return m;
        }

        /** Сума гармонік в епоху t. */
        public double seasonal(double t) {
            return annual.at(t) + (semiannual == null ? 0.0 : semiannual.at(t));
        }

        /** Сума оцінених стрибків, що відбулися не пізніше t. */
        public double stepsAt(double t) {
            double s = 0;
            for (int j = 0; j < steps.length; j++) {
                if (!Double.isNaN(steps[j]) && t >= stepEpochs[j]) {
                    s += steps[j];
                }
            }
            return s;
        }
    }

    /**
     * Оцінює модель.
     *
     * @param t епохи, десятковий рік
     * @param y значення (NaN — пропуск)
     * @param sigma σ значень або null — рівні ваги
     * @param tRef опорна епоха тренду
     * @param semiannual чи оцінювати піврічну гармоніку
     * @param stepEpochs епохи стрибків; стрибки без даних з обох боків не оцінюються
     * @throws IllegalArgumentException якщо значень не більше, ніж параметрів
     */
    public static Result fit(double[] t, double[] y, double[] sigma, double tRef, boolean semiannual,
            double[] stepEpochs) {
        if (t.length != y.length || (sigma != null && sigma.length != y.length)) {
            throw new IllegalArgumentException("довжини t, y і σ різні");
        }
        int n = 0;
        double tMin = Double.POSITIVE_INFINITY;
        double tMax = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < y.length; i++) {
            if (valid(y, sigma, i)) {
                n++;
                tMin = Math.min(tMin, t[i]);
                tMax = Math.max(tMax, t[i]);
            }
        }
        // Стрибок оцінюється, лише якщо є дані до і після нього (інакше стовпець H збігається з нулем
        // або зі стовпцем зсуву).
        int[] stepColumn = new int[stepEpochs.length];
        int harmonics = semiannual ? SEMIANNUAL : ANNUAL;
        int p = BASE_PARAMETERS + 2 * harmonics;
        for (int j = 0; j < stepEpochs.length; j++) {
            stepColumn[j] = stepEpochs[j] > tMin && stepEpochs[j] <= tMax ? p++ : -1;
        }
        if (n <= p) {
            throw new IllegalArgumentException("значень " + n + " не більше, ніж параметрів " + p);
        }

        // Зважена матриця плану √w·A і вектор √w·y.
        double[][] a = new double[n][p];
        double[] b = new double[n];
        double[] sw = new double[n];
        int r = 0;
        for (int i = 0; i < y.length; i++) {
            if (!valid(y, sigma, i)) {
                continue;
            }
            double s = sigma == null ? 1.0 : 1.0 / sigma[i];
            sw[r] = s;
            double[] row = a[r];
            row[0] = s;
            row[1] = s * (t[i] - tRef);
            for (int k = 1; k <= harmonics; k++) {
                double w = 2 * Math.PI * k * t[i];
                row[2 * k] = s * Math.cos(w);
                row[2 * k + 1] = s * Math.sin(w);
            }
            for (int j = 0; j < stepEpochs.length; j++) {
                if (stepColumn[j] >= 0 && t[i] >= stepEpochs[j]) {
                    row[stepColumn[j]] = s;
                }
            }
            b[r] = s * y[i];
            r++;
        }
        RealMatrix am = new Array2DRowRealMatrix(a, false);
        RealVector x = new QRDecomposition(am).getSolver().solve(new ArrayRealVector(b, false));

        // Залишки і апостеріорна дисперсія одиниці ваги.
        RealVector res = am.operate(x).subtract(new ArrayRealVector(b, false));
        double rwr = res.dotProduct(res);
        double sumW = 0;
        for (double s : sw) {
            sumW += s * s;
        }
        double wrms = Math.sqrt(rwr / sumW);
        double s0sq = rwr / (n - p);
        RealMatrix cov = new LUDecomposition(am.transposeMultiply(am)).getSolver().getInverse().scalarMultiply(s0sq);

        double[] steps = new double[stepEpochs.length];
        Arrays.fill(steps, Double.NaN);
        for (int j = 0; j < stepEpochs.length; j++) {
            if (stepColumn[j] >= 0) {
                steps[j] = x.getEntry(stepColumn[j]);
            }
        }
        Harmonic annual = harmonic(x, cov, ANNUAL);
        Harmonic semi = semiannual ? harmonic(x, cov, SEMIANNUAL) : null;
        return new Result(tRef, x.getEntry(0), x.getEntry(1), Math.sqrt(cov.getEntry(1, 1)), annual, semi, steps,
                stepEpochs.clone(), wrms, n);
    }

    /**
     * Зважене СКВ ряду: √(Σ wᵢ rᵢ² / Σ wᵢ), wᵢ = 1/σᵢ²; NaN пропускаються.
     *
     * @param sigma σ або null — рівні ваги
     */
    public static double wrms(double[] r, double[] sigma) {
        double num = 0;
        double den = 0;
        for (int i = 0; i < r.length; i++) {
            if (!valid(r, sigma, i)) {
                continue;
            }
            double w = sigma == null ? 1.0 : 1.0 / (sigma[i] * sigma[i]);
            num += w * r[i] * r[i];
            den += w;
        }
        return Math.sqrt(num / den);
    }

    private static boolean valid(double[] y, double[] sigma, int i) {
        return !Double.isNaN(y[i]) && (sigma == null || (sigma[i] > 0 && Double.isFinite(sigma[i])));
    }

    /**
     * Амплітуда й фаза гармоніки k та їх похибки (лінеаризація):
     * σ_A² = (c²σc² + s²σs² + 2cs·σcs)/A², σ_φ² = (s²σc² + c²σs² − 2cs·σcs)/A⁴ (рад, кут 2πkφ).
     */
    private static Harmonic harmonic(RealVector x, RealMatrix cov, int k) {
        int ic = 2 * k;
        int is = 2 * k + 1;
        double c = x.getEntry(ic);
        double s = x.getEntry(is);
        double vc = cov.getEntry(ic, ic);
        double vs = cov.getEntry(is, is);
        double vcs = cov.getEntry(ic, is);
        double amp = Math.hypot(c, s);
        double ampSigma = Math.sqrt((c * c * vc + s * s * vs + 2 * c * s * vcs)) / amp;
        double angleSigma = Math.sqrt(s * s * vc + c * c * vs - 2 * c * s * vcs) / (amp * amp);
        double period = DAYS_PER_YEAR / k;
        double phase = Math.atan2(s, c) / (2 * Math.PI) * period;
        if (phase < 0) {
            phase += period;
        }
        double phaseSigma = angleSigma / (2 * Math.PI) * period;
        return new Harmonic(c, s, amp, ampSigma, phase, phaseSigma, k);
    }
}
