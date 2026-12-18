package ua.geodesy.gracegw.hydro;

import static ua.geodesy.gracegw.hydro.HydroConstants.EARTH_MEAN_RADIUS;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import ua.geodesy.gracegw.sh.GeographicGrid;

/**
 * Маска регіону на регулярній сітці: частка площі кожної клітинки, що лежить усередині регіону.
 * Регіон — перетин груп полігонів, кожна група — об'єднання полігонів (наприклад, басейн із сотень
 * суббасейнів HydroBASINS ∩ кордон України).
 *
 * <p>Частку оцінюємо за s × s підточками в центрах підклітинок. Вага підрядка пропорційна його площі
 * на сфері, sin φₙ − sin φₛ; у межах одного підрядка підточки рівноважні. Обчислення йде рядками:
 * для кожної паралелі підрядка будуються інтервали «всередині» (перетини з межею, {@link Polygon#intervals}),
 * об'єднуються в групі й перетинаються між групами. Тож вартість пропорційна (кількість підрядків) ×
 * (кількість ребер) + (кількість підточок) × log, а не їхньому добутку.
 *
 * <p>Зважене середнє поля по регіону: Σ fᵢⱼ·Aᵢⱼ·vᵢⱼ / Σ fᵢⱼ·Aᵢⱼ, де Aᵢⱼ — площа клітинки
 * ({@link GeographicGrid#cellArea}); клітинки без даних (NaN) пропускаються з перенормуванням ваг.
 */
public final class RegionMask {

    private final GeographicGrid grid;
    private final double[][] fraction;

    private RegionMask(GeographicGrid grid, double[][] fraction) {
        this.grid = grid;
        this.fraction = fraction;
    }

    /**
     * Маска перетину груп полігонів (усередині, якщо точка лежить хоча б в одному полігоні кожної групи).
     *
     * @param grid регулярна сітка з реєстрацією за клітинками
     * @param subdivisions кількість підточок уздовж кожної осі клітинки, ≥ 1
     * @param groups групи полігонів, хоча б одна, кожна непорожня
     */
    @SafeVarargs
    public static RegionMask of(GeographicGrid grid, int subdivisions, List<Polygon>... groups) {
        if (grid.isGaussLegendre()) {
            throw new IllegalArgumentException("Потрібна регулярна сітка з межами клітинок");
        }
        if (subdivisions < 1) {
            throw new IllegalArgumentException("Кількість підточок має бути ≥ 1: " + subdivisions);
        }
        if (groups.length == 0) {
            throw new IllegalArgumentException("Потрібна хоча б одна група полігонів");
        }
        double south = Double.NEGATIVE_INFINITY;
        double north = Double.POSITIVE_INFINITY;
        for (List<Polygon> g : groups) {
            if (g.isEmpty()) {
                throw new IllegalArgumentException("Порожня група полігонів");
            }
            south = Math.max(south, g.stream().mapToDouble(Polygon::south).min().orElseThrow());
            north = Math.min(north, g.stream().mapToDouble(Polygon::north).max().orElseThrow());
        }
        int nlat = grid.nlat();
        int nlon = grid.nlon();
        int s = subdivisions;
        double[][] frac = new double[nlat][nlon];
        double[] x = new double[s];
        for (int i = 0; i < nlat; i++) {
            double latS = grid.latSouthBound(i);
            double latN = grid.latNorthBound(i);
            if (latN < south || latS > north) {
                continue;
            }
            double h = (latN - latS) / s;
            double[] count = new double[nlon];
            double wsum = 0;
            for (int r = 0; r < s; r++) {
                double lo = Math.sin(Math.toRadians(latS + r * h));
                double hi = Math.sin(Math.toRadians(latS + (r + 1) * h));
                double w = hi - lo;
                wsum += w;
                double lat = latS + (r + 0.5) * h;
                double[] inside = null;
                for (List<Polygon> g : groups) {
                    double[] u = union(g, lat);
                    inside = inside == null ? u : intersect(inside, u);
                    if (inside.length == 0) {
                        break;
                    }
                }
                if (inside.length == 0) {
                    continue;
                }
                for (int j = 0; j < nlon; j++) {
                    double lonW = grid.lonWestBound(j);
                    double dl = (grid.lonEastBound(j) - lonW) / s;
                    int n = 0;
                    for (int c = 0; c < s; c++) {
                        x[c] = Polygon.wrap(lonW + (c + 0.5) * dl);
                        if (isInside(inside, x[c])) {
                            n++;
                        }
                    }
                    count[j] += w * n / s;
                }
            }
            for (int j = 0; j < nlon; j++) {
                frac[i][j] = count[j] / wsum;
            }
        }
        return new RegionMask(grid, frac);
    }

    /** Об'єднання інтервалів «всередині» полігонів групи на паралелі: відсортовані пари [a₀, b₀, a₁, b₁, …]. */
    private static double[] union(List<Polygon> group, double lat) {
        List<double[]> pairs = new ArrayList<>();
        for (Polygon p : group) {
            double[] c = p.intervals(lat);
            for (int k = 0; k + 1 < c.length; k += 2) {
                pairs.add(new double[] {c[k], c[k + 1]});
            }
        }
        pairs.sort((a, b) -> Double.compare(a[0], b[0]));
        double[] out = new double[2 * pairs.size()];
        int k = 0;
        for (double[] p : pairs) {
            if (k > 0 && p[0] <= out[k - 1]) {
                out[k - 1] = Math.max(out[k - 1], p[1]);
            } else {
                out[k++] = p[0];
                out[k++] = p[1];
            }
        }
        return Arrays.copyOf(out, k);
    }

    /** Перетин двох відсортованих наборів непересічних інтервалів. */
    private static double[] intersect(double[] a, double[] b) {
        double[] out = new double[a.length + b.length];
        int k = 0;
        int i = 0;
        int j = 0;
        while (i < a.length && j < b.length) {
            double lo = Math.max(a[i], b[j]);
            double hi = Math.min(a[i + 1], b[j + 1]);
            if (lo < hi) {
                out[k++] = lo;
                out[k++] = hi;
            }
            if (a[i + 1] < b[j + 1]) {
                i += 2;
            } else {
                j += 2;
            }
        }
        return Arrays.copyOf(out, k);
    }

    /** Чи лежить x в одному з інтервалів [a, b) (двійковий пошук за початками). */
    private static boolean isInside(double[] iv, double x) {
        int lo = 0;
        int hi = iv.length / 2 - 1;
        int found = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (iv[2 * mid] <= x) {
                found = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return found >= 0 && x < iv[2 * found + 1];
    }

    public GeographicGrid grid() {
        return grid;
    }

    /** Частка площі клітинки (i, j) усередині регіону, 0…1. */
    public double fraction(int i, int j) {
        return fraction[i][j];
    }

    /** Копія часток nlat × nlon (для запису маски в netCDF). */
    public double[][] fractions() {
        double[][] out = new double[fraction.length][];
        for (int i = 0; i < fraction.length; i++) {
            out[i] = fraction[i].clone();
        }
        return out;
    }

    /** Площа регіону на сфері радіуса {@link HydroConstants#EARTH_MEAN_RADIUS}, м². */
    public double area() {
        double sum = 0;
        for (int i = 0; i < fraction.length; i++) {
            for (int j = 0; j < fraction[i].length; j++) {
                if (fraction[i][j] > 0) {
                    sum += fraction[i][j] * grid.cellArea(i, j);
                }
            }
        }
        return sum * EARTH_MEAN_RADIUS * EARTH_MEAN_RADIUS;
    }

    /**
     * Частка площі регіону (ваги «частка × площа клітинки»), де поле має значення (не NaN): 0…1.
     */
    public double coverage(double[][] values) {
        if (values.length != fraction.length || values.length > 0 && values[0].length != fraction[0].length) {
            throw new IllegalArgumentException("Розмір поля не збігається з сіткою маски");
        }
        double all = 0;
        double valid = 0;
        for (int i = 0; i < fraction.length; i++) {
            for (int j = 0; j < fraction[i].length; j++) {
                if (fraction[i][j] > 0) {
                    double w = fraction[i][j] * grid.cellArea(i, j);
                    all += w;
                    if (!Double.isNaN(values[i][j])) {
                        valid += w;
                    }
                }
            }
        }
        return all > 0 ? valid / all : 0.0;
    }

    /**
     * Середнє поля по регіону з вагами «частка × площа клітинки»; NaN пропускаються.
     *
     * @return середнє або NaN, якщо в регіоні немає жодного значення
     */
    public double mean(double[][] values) {
        if (values.length != fraction.length || values.length > 0 && values[0].length != fraction[0].length) {
            throw new IllegalArgumentException("Розмір поля не збігається з сіткою маски");
        }
        double sw = 0;
        double swv = 0;
        for (int i = 0; i < fraction.length; i++) {
            if (values[i].length != fraction[i].length) {
                throw new IllegalArgumentException("Рядок " + i + " має іншу довжину");
            }
            for (int j = 0; j < fraction[i].length; j++) {
                double v = values[i][j];
                if (fraction[i][j] > 0 && !Double.isNaN(v)) {
                    double w = fraction[i][j] * grid.cellArea(i, j);
                    sw += w;
                    swv += w * v;
                }
            }
        }
        return sw > 0 ? swv / sw : Double.NaN;
    }
}
