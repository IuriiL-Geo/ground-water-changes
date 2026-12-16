package ua.geodesy.gracegw.sh;

/**
 * Сферично-гармонічний аналіз: коефіцієнти
 * <pre>
 *   C̄nm, S̄nm = (1/4π) ∫ f(θ,λ) P̄nm(cos θ) {cos mλ, sin mλ} dΩ
 * </pre>
 * для повністю нормованих функцій (нормування 4π; Heiskanen &amp; Moritz, 1967, рівн. 1-74 [перевірити]).
 */
public final class ShAnalysis {

    private ShAnalysis() {
    }

    /**
     * Точний аналіз на сітці Гауса–Лежандра (Sneeuw, 1994, GJI 118 [рівняння перевірити]):
     * <pre>
     *   C̄nm = (1/4π) Σᵢ wᵢ P̄nm(tᵢ) · Δλ Σⱼ f(tᵢ, λⱼ) cos mλⱼ,   Δλ = 2π/nlon,
     * </pre>
     * і так само S̄nm із sin mλⱼ. Для поля степеня ≤ N′ (N′ — степінь сітки) і N ≤ N′ результат
     * точний з точністю округлення: квадратура Гауса–Лежандра з N′+1 вузлами точна для поліномів
     * степеня ≤ 2N′+1 за t, а рівновіддалена сума за 2N′+2 довготами — для тригонометричних
     * поліномів степеня ≤ 2N′+1.
     *
     * @param values значення на сітці {@code [nlat][nlon]}
     * @param grid сітка з {@link GeographicGrid#gaussLegendre(int)}
     * @param maxDegree степінь аналізу N ≤ степеня сітки
     */
    public static ShCoefficients gaussLegendre(double[][] values, GeographicGrid grid, int maxDegree) {
        if (!grid.isGaussLegendre()) {
            throw new IllegalArgumentException("Точний аналіз потребує сітки Гауса–Лежандра");
        }
        if (maxDegree < 0 || maxDegree > grid.gaussDegree()) {
            throw new IllegalArgumentException(
                    "Степінь аналізу має бути в [0, " + grid.gaussDegree() + "]: " + maxDegree);
        }
        grid.checkValues(values);
        int nlon = grid.nlon();
        int stride = maxDegree + 1;
        double[] cosTable = new double[nlon * stride];
        double[] sinTable = new double[nlon * stride];
        for (int j = 0; j < nlon; j++) {
            double lambda = grid.longitudeRad(j);
            for (int m = 0; m <= maxDegree; m++) {
                cosTable[j * stride + m] = Math.cos(m * lambda);
                sinTable[j * stride + m] = Math.sin(m * lambda);
            }
        }
        NormalizedLegendre legendre = new NormalizedLegendre(maxDegree);
        double[] p = new double[NormalizedLegendre.size(maxDegree)];
        double[] a = new double[stride];
        double[] b = new double[stride];
        ShCoefficients out = new ShCoefficients(maxDegree);
        double[] c = out.cArray();
        double[] s = out.sArray();
        for (int i = 0; i < grid.nlat(); i++) {
            // Коефіцієнти Фур'є рядка: aₘ = Σⱼ f cos mλⱼ, bₘ = Σⱼ f sin mλⱼ.
            java.util.Arrays.fill(a, 0.0);
            java.util.Arrays.fill(b, 0.0);
            double[] row = values[i];
            for (int j = 0; j < nlon; j++) {
                double f = row[j];
                int base = j * stride;
                for (int m = 0; m <= maxDegree; m++) {
                    a[m] += f * cosTable[base + m];
                    b[m] += f * sinTable[base + m];
                }
            }
            // wᵢ·Δλ/(4π) = wᵢ·(2π/nlon)/(4π) = wᵢ/(2·nlon).
            double factor = grid.gaussWeight(i) / (2.0 * nlon);
            legendre.compute(grid.cosTheta(i), grid.sinTheta(i), p);
            accumulate(p, a, b, factor, maxDegree, c, s);
        }
        return out;
    }

    /**
     * Аналіз середніх по клітинках регулярної сітки (Colombo, 1981, OSU Rep. 310 [перевірити]):
     * <pre>
     *   C̄nm = (1/4π) Σᵢⱼ f̄ᵢⱼ · ĪP̄nm(θ₁ᵢ, θ₂ᵢ) · ∫_{λWⱼ}^{λEⱼ} cos mλ dλ,
     * </pre>
     * і так само S̄nm із sin mλ. Для поля, сталого в кожній клітинці, формула точна; для реального
     * поля похибку визначають самі дані (осереднення блоками й аліасинг вищих степенів).
     * Поза сіткою поле вважається нульовим (регіональні сітки; GLDAS без Антарктиди).
     *
     * <p>Інтеграли за довготою — аналітичні, у формі без віднімання близьких чисел:
     * ∫cos mλ dλ = (2/m)·cos(mλc)·sin(mΔλ/2), ∫sin mλ dλ = (2/m)·sin(mλc)·sin(mΔλ/2),
     * λc — середина клітинки; при m = 0 — Δλ і 0.
     *
     * @param values середні по клітинках {@code [nlat][nlon]}, без NaN (пропуски заповнює викликач)
     * @param grid регулярна сітка з {@link GeographicGrid#regular}
     * @param maxDegree степінь аналізу N ≥ 0
     */
    public static ShCoefficients blockMeans(double[][] values, GeographicGrid grid, int maxDegree) {
        if (grid.isGaussLegendre()) {
            throw new IllegalArgumentException("Аналіз середніх по клітинках потребує регулярної сітки");
        }
        if (maxDegree < 0) {
            throw new IllegalArgumentException("Степінь має бути ≥ 0: " + maxDegree);
        }
        grid.checkValues(values);
        int nlon = grid.nlon();
        int stride = maxDegree + 1;
        double[] cosTable = new double[nlon * stride];
        double[] sinTable = new double[nlon * stride];
        for (int j = 0; j < nlon; j++) {
            double west = Math.toRadians(grid.lonWestBound(j));
            double east = Math.toRadians(grid.lonEastBound(j));
            double centre = 0.5 * (west + east);
            double halfWidth = 0.5 * (east - west);
            cosTable[j * stride] = east - west;
            sinTable[j * stride] = 0.0;
            for (int m = 1; m <= maxDegree; m++) {
                double amp = 2.0 / m * Math.sin(m * halfWidth);
                cosTable[j * stride + m] = amp * Math.cos(m * centre);
                sinTable[j * stride + m] = amp * Math.sin(m * centre);
            }
        }
        IntegratedLegendre integrated = new IntegratedLegendre(maxDegree);
        double[] ip = new double[NormalizedLegendre.size(maxDegree)];
        double[] a = new double[stride];
        double[] b = new double[stride];
        ShCoefficients out = new ShCoefficients(maxDegree);
        double factor = 1.0 / (4.0 * Math.PI);
        for (int i = 0; i < grid.nlat(); i++) {
            java.util.Arrays.fill(a, 0.0);
            java.util.Arrays.fill(b, 0.0);
            boolean nonZero = false;
            double[] row = values[i];
            for (int j = 0; j < nlon; j++) {
                double f = row[j];
                if (f == 0.0) {
                    continue;
                }
                nonZero = true;
                int base = j * stride;
                for (int m = 0; m <= maxDegree; m++) {
                    a[m] += f * cosTable[base + m];
                    b[m] += f * sinTable[base + m];
                }
            }
            if (!nonZero) {
                continue; // рядок з нулів (наприклад, океан) нічого не додає
            }
            // θ = 90° − φ; обмеження до [0, π] прибирає вихід за межі на одиницю округлення.
            double theta1 = Math.max(0.0, Math.toRadians(90.0 - grid.latNorthBound(i)));
            double theta2 = Math.min(Math.PI, Math.toRadians(90.0 - grid.latSouthBound(i)));
            integrated.integrate(theta1, theta2, ip);
            accumulate(ip, a, b, factor, maxDegree, out.cArray(), out.sArray());
        }
        return out;
    }

    /** C̄nm += factor·P̄nm·aₘ, S̄nm += factor·P̄nm·bₘ (S̄n0 лишається 0). */
    static void accumulate(double[] p, double[] a, double[] b, double factor, int maxDegree,
            double[] c, double[] s) {
        for (int m = 0; m <= maxDegree; m++) {
            double fa = factor * a[m];
            double fb = m == 0 ? 0.0 : factor * b[m];
            for (int n = m; n <= maxDegree; n++) {
                int k = NormalizedLegendre.index(n, m);
                c[k] += p[k] * fa;
                s[k] += p[k] * fb;
            }
        }
    }
}
