package ua.geodesy.gracegw.hydro;

import static ua.geodesy.gracegw.hydro.HydroConstants.FULL_CIRCLE_DEG;
import static ua.geodesy.gracegw.hydro.HydroConstants.HALF_CIRCLE_DEG;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Полігон з кількох кілець у координатах (довгота, широта), градуси, — один запис межі (країна з
 * островами, суббасейн). Належність точки — за правилом парності перетинів: зовнішні кільця й отвори
 * не потрібно розрізняти, а окремі частини просто додаються. Ребра — відрізки в площині (довгота,
 * широта), як у самих файлах меж; довготи полігонів — у межах [−180°, 180°], полігони через
 * антимеридіан не підтримуються (для Європи не потрібні).
 *
 * <p>Перетин ребра з паралеллю y рахується за напіввідкритим правилом (y₁ ≤ y) ≠ (y₂ ≤ y), тож вершина
 * на самій паралелі враховується рівно один раз. Об'єкт незмінний.
 */
public final class Polygon {

    private final double[][] xs;
    private final double[][] ys;
    private final double west;
    private final double east;
    private final double south;
    private final double north;

    private Polygon(double[][] xs, double[][] ys) {
        this.xs = xs;
        this.ys = ys;
        double w = Double.POSITIVE_INFINITY;
        double e = Double.NEGATIVE_INFINITY;
        double s = Double.POSITIVE_INFINITY;
        double n = Double.NEGATIVE_INFINITY;
        for (int r = 0; r < xs.length; r++) {
            for (int i = 0; i < xs[r].length; i++) {
                w = Math.min(w, xs[r][i]);
                e = Math.max(e, xs[r][i]);
                s = Math.min(s, ys[r][i]);
                n = Math.max(n, ys[r][i]);
            }
        }
        west = w;
        east = e;
        south = s;
        north = n;
    }

    /**
     * Полігон з кілець {@code ring[0]} — довготи, {@code ring[1]} — широти (як дає
     * {@link ua.geodesy.gracegw.io.ShapefileReader}); кільце може бути замкненим або ні.
     *
     * @throws IllegalArgumentException якщо кілець немає або кільце має менше трьох різних вершин
     */
    public static Polygon of(List<double[][]> rings) {
        if (rings.isEmpty()) {
            throw new IllegalArgumentException("Полігон без кілець");
        }
        List<double[]> x = new ArrayList<>();
        List<double[]> y = new ArrayList<>();
        for (double[][] ring : rings) {
            if (ring.length != 2 || ring[0].length != ring[1].length) {
                throw new IllegalArgumentException("Кільце має бути масивом [2][n]");
            }
            int n = ring[0].length;
            boolean closed = n > 1 && ring[0][0] == ring[0][n - 1] && ring[1][0] == ring[1][n - 1];
            int m = closed ? n - 1 : n;
            if (m < 3) {
                throw new IllegalArgumentException("Кільце має менше трьох вершин: " + m);
            }
            x.add(Arrays.copyOf(ring[0], m));
            y.add(Arrays.copyOf(ring[1], m));
        }
        return new Polygon(x.toArray(double[][]::new), y.toArray(double[][]::new));
    }

    public double west() {
        return west;
    }

    public double east() {
        return east;
    }

    public double south() {
        return south;
    }

    public double north() {
        return north;
    }

    /** Довгота у [−180°, 180°). */
    static double wrap(double lon) {
        double x = (lon + HALF_CIRCLE_DEG) % FULL_CIRCLE_DEG;
        if (x < 0) {
            x += FULL_CIRCLE_DEG;
        }
        return x - HALF_CIRCLE_DEG;
    }

    /**
     * Відсортовані довготи перетинів межі з паралеллю {@code lat}: точки паралелі між елементами
     * 0 і 1, 2 і 3, … лежать усередині полігона. Кількість елементів завжди парна.
     */
    public double[] intervals(double lat) {
        if (lat < south || lat > north) {
            return new double[0];
        }
        double[] out = new double[8];
        int k = 0;
        for (int r = 0; r < xs.length; r++) {
            double[] x = xs[r];
            double[] y = ys[r];
            int n = x.length;
            for (int i = 0, j = n - 1; i < n; j = i++) {
                if ((y[i] <= lat) != (y[j] <= lat)) {
                    if (k == out.length) {
                        out = Arrays.copyOf(out, 2 * k);
                    }
                    out[k++] = x[j] + (lat - y[j]) * (x[i] - x[j]) / (y[i] - y[j]);
                }
            }
        }
        double[] res = Arrays.copyOf(out, k);
        Arrays.sort(res);
        return res;
    }

    /** Чи лежить точка всередині (довгота в будь-якій конвенції, приводиться до [−180°, 180°)). */
    public boolean contains(double lon, double lat) {
        double x = wrap(lon);
        if (x < west || x > east) {
            return false;
        }
        double[] c = intervals(lat);
        int below = 0;
        while (below < c.length && c[below] < x) {
            below++;
        }
        return (below & 1) == 1;
    }
}
