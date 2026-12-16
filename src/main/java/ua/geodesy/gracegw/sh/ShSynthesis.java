package ua.geodesy.gracegw.sh;

import java.util.stream.IntStream;

/**
 * Сферично-гармонічний синтез із вагами за степенем:
 * <pre>
 *   f(θ, λ) = Σₙ₌₀ᴺ wₙ Σₘ₌₀ⁿ P̄nm(cos θ) [C̄nm cos mλ + S̄nm sin mλ]
 * </pre>
 * (Heiskanen &amp; Moritz, 1967, рівн. 1-71 [перевірити]). Фізичні множники за степенем — для EWH
 * a·ρe/(3ρw)·(2n+1)/(1+k′n)·W̃n (Wahr et al., 1998, рівн. 14 [перевірити]), для вертикальних зміщень
 * a·h′n/(1+k′n)·W̃n — обчислюють пакети {@code corr} і {@code filter} і передають як wₙ.
 *
 * <p>Схема для сітки: для кожної широти один раз обчислюємо P̄nm і суми за степенем
 * Aₘ = Σₙ wₙP̄nmC̄nm, Bₘ = Σₙ wₙP̄nmS̄nm, далі f(λⱼ) = Σₘ (Aₘ cos mλⱼ + Bₘ sin mλⱼ) з таблицею
 * cos mλⱼ, sin mλⱼ. Рядки широт незалежні й рахуються паралельно; кожне значення обчислюється
 * в тому самому порядку, тож результат не залежить від кількості потоків.
 */
public final class ShSynthesis {

    private ShSynthesis() {
    }

    /**
     * Синтез на сітці.
     *
     * @param x коефіцієнти до степеня N
     * @param degreeWeights ваги w₀…wN (довжина N+1) або null, що означає wₙ = 1
     * @param grid сітка
     * @return значення {@code [nlat][nlon]}
     */
    public static double[][] grid(ShCoefficients x, double[] degreeWeights, GeographicGrid grid) {
        int nmax = x.maxDegree();
        double[] w = weights(degreeWeights, nmax);
        NormalizedLegendre legendre = new NormalizedLegendre(nmax);
        int nlon = grid.nlon();
        int stride = nmax + 1;
        // Таблиці cos mλⱼ і sin mλⱼ, рядок j — усі m підряд.
        double[] cosTable = new double[nlon * stride];
        double[] sinTable = new double[nlon * stride];
        for (int j = 0; j < nlon; j++) {
            double lambda = grid.longitudeRad(j);
            for (int m = 0; m <= nmax; m++) {
                cosTable[j * stride + m] = Math.cos(m * lambda);
                sinTable[j * stride + m] = Math.sin(m * lambda);
            }
        }
        double[][] out = new double[grid.nlat()][nlon];
        IntStream.range(0, grid.nlat()).parallel().forEach(i -> {
            double[] p = new double[NormalizedLegendre.size(nmax)];
            double[] a = new double[stride];
            double[] b = new double[stride];
            legendre.compute(grid.cosTheta(i), grid.sinTheta(i), p);
            orderSums(x, w, p, a, b);
            double[] row = out[i];
            for (int j = 0; j < nlon; j++) {
                int base = j * stride;
                double sum = 0.0;
                for (int m = 0; m <= nmax; m++) {
                    sum += a[m] * cosTable[base + m] + b[m] * sinTable[base + m];
                }
                row[j] = sum;
            }
        });
        return out;
    }

    /**
     * Синтез в одній точці.
     *
     * @param latDeg широта, градуси
     * @param lonDeg довгота, градуси
     */
    public static double point(ShCoefficients x, double[] degreeWeights, double latDeg, double lonDeg) {
        return points(x, degreeWeights, new double[] {latDeg}, new double[] {lonDeg})[0];
    }

    /**
     * Синтез у довільних точках (наприклад, ГНСС-станціях).
     *
     * @param latDeg широти, градуси
     * @param lonDeg довготи, градуси (та сама довжина)
     */
    public static double[] points(ShCoefficients x, double[] degreeWeights, double[] latDeg, double[] lonDeg) {
        if (latDeg.length != lonDeg.length) {
            throw new IllegalArgumentException(
                    "Довжини масивів широт і довгот різні: " + latDeg.length + " і " + lonDeg.length);
        }
        int nmax = x.maxDegree();
        double[] w = weights(degreeWeights, nmax);
        NormalizedLegendre legendre = new NormalizedLegendre(nmax);
        double[] p = new double[NormalizedLegendre.size(nmax)];
        double[] a = new double[nmax + 1];
        double[] b = new double[nmax + 1];
        double[] out = new double[latDeg.length];
        for (int k = 0; k < latDeg.length; k++) {
            double phi = Math.toRadians(latDeg[k]);
            // θ = π/2 − φ: cos θ = sin φ, sin θ = cos φ.
            legendre.compute(Math.sin(phi), Math.cos(phi), p);
            orderSums(x, w, p, a, b);
            double lambda = Math.toRadians(lonDeg[k]);
            double sum = 0.0;
            for (int m = 0; m <= nmax; m++) {
                sum += a[m] * Math.cos(m * lambda) + b[m] * Math.sin(m * lambda);
            }
            out[k] = sum;
        }
        return out;
    }

    /** Aₘ = Σₙ wₙP̄nmC̄nm, Bₘ = Σₙ wₙP̄nmS̄nm для однієї широти. */
    private static void orderSums(ShCoefficients x, double[] w, double[] p, double[] a, double[] b) {
        double[] c = x.cArray();
        double[] s = x.sArray();
        int nmax = x.maxDegree();
        for (int m = 0; m <= nmax; m++) {
            double am = 0.0;
            double bm = 0.0;
            for (int n = m; n <= nmax; n++) {
                int k = NormalizedLegendre.index(n, m);
                double wp = w[n] * p[k];
                am += wp * c[k];
                bm += wp * s[k];
            }
            a[m] = am;
            b[m] = bm;
        }
    }

    private static double[] weights(double[] degreeWeights, int nmax) {
        if (degreeWeights == null) {
            double[] w = new double[nmax + 1];
            java.util.Arrays.fill(w, 1.0);
            return w;
        }
        if (degreeWeights.length != nmax + 1) {
            throw new IllegalArgumentException(
                    "Ваг за степенем має бути " + (nmax + 1) + ", а не " + degreeWeights.length);
        }
        return degreeWeights;
    }
}
