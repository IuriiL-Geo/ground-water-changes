package ua.geodesy.gracegw.sh;

import static ua.geodesy.gracegw.sh.ShConstants.NEWTON_MAX_ITERATIONS;
import static ua.geodesy.gracegw.sh.ShConstants.NEWTON_TOLERANCE;

/**
 * Квадратура Гауса–Лежандра з K вузлами на [-1, 1]: ∫₋₁¹ f(t) dt ≈ Σ wᵢ f(tᵢ),
 * точна для поліномів степеня ≤ 2K − 1.
 *
 * <p>Вузли — корені Pₖ(t), уточнені методом Ньютона від наближення Трікомі;
 * Pₖ і P′ₖ — рекурсією Бонне. Вузли впорядковано за зростанням; симетрію
 * tₖ₋₁₋ᵢ = −tᵢ забезпечено точно.
 */
public final class GaussLegendreQuadrature {

    private final double[] nodes;
    private final double[] weights;

    /**
     * @param k кількість вузлів, k ≥ 1
     */
    public GaussLegendreQuadrature(int k) {
        if (k < 1) {
            throw new IllegalArgumentException("Кількість вузлів має бути ≥ 1: " + k);
        }
        nodes = new double[k];
        weights = new double[k];
        int half = (k + 1) / 2;
        for (int i = 0; i < half; i++) {
            // Початкове наближення i-го кореня (від t = 1 вниз), наближення Трікомі:
            // tᵢ ≈ cos(π(i + 3/4)/(k + 1/2)) (Abramowitz & Stegun, 1964, 22.16.6 [номер перевірити]).
            double t = Math.cos(Math.PI * (i + 0.75) / (k + 0.5));
            double dp = 0.0;
            for (int iter = 0; iter < NEWTON_MAX_ITERATIONS; iter++) {
                double[] pd = legendreAndDerivative(k, t);
                dp = pd[1];
                double step = pd[0] / dp;
                t -= step;
                if (Math.abs(step) <= NEWTON_TOLERANCE) {
                    break;
                }
            }
            dp = legendreAndDerivative(k, t)[1];
            // Вага: wᵢ = 2 / ((1 − tᵢ²)·[P′ₖ(tᵢ)]²) (Abramowitz & Stegun, 1964, 25.4.29).
            double w = 2.0 / ((1.0 - t) * (1.0 + t) * dp * dp);
            boolean middle = (k % 2 == 1) && (i == half - 1);
            if (middle) {
                t = 0.0;
            }
            nodes[i] = -t;
            nodes[k - 1 - i] = t; // для середнього вузла записується +0.0
            weights[k - 1 - i] = w;
            weights[i] = w;
        }
    }

    /**
     * Pₖ(t) і P′ₖ(t). Рекурсія Бонне: (j+1)Pⱼ₊₁ = (2j+1)·t·Pⱼ − j·Pⱼ₋₁
     * (Abramowitz & Stegun, 1964, 22.7.10); похідна:
     * (1 − t²)·P′ₖ = k·(Pₖ₋₁ − t·Pₖ) (Abramowitz & Stegun, 1964, 22.8.5 [номер перевірити]).
     */
    private static double[] legendreAndDerivative(int k, double t) {
        double p0 = 1.0;
        double p1 = t;
        if (k == 0) {
            return new double[] {1.0, 0.0};
        }
        for (int j = 1; j < k; j++) {
            double p2 = ((2.0 * j + 1.0) * t * p1 - j * p0) / (j + 1.0);
            p0 = p1;
            p1 = p2;
        }
        double dp = k * (p0 - t * p1) / ((1.0 - t) * (1.0 + t));
        return new double[] {p1, dp};
    }

    /** Кількість вузлів K. */
    public int size() {
        return nodes.length;
    }

    /** i-й вузол tᵢ, вузли зростають. */
    public double node(int i) {
        return nodes[i];
    }

    /** Вага i-го вузла. */
    public double weight(int i) {
        return weights[i];
    }

    /** Копія масиву вузлів. */
    public double[] nodes() {
        return nodes.clone();
    }

    /** Копія масиву ваг. */
    public double[] weights() {
        return weights.clone();
    }
}
