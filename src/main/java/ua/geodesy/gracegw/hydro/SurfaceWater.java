package ua.geodesy.gracegw.hydro;

import static ua.geodesy.gracegw.hydro.HydroConstants.KM3_TO_M3;
import static ua.geodesy.gracegw.hydro.HydroConstants.M_TO_MM;

import java.util.Map;
import ua.geodesy.gracegw.filter.FilterChain;
import ua.geodesy.gracegw.sh.GeographicGrid;

/**
 * Запаси поверхневих вод (водосховищ) у регіоні, мм EWH.
 *
 * <p>Маса кожного водосховища розподіляється рівномірно по його дзеркалу (полігон HydroLAKES), тобто
 * ΔV = 1 км³ дає шар 10⁹ м³ / A_дзеркала. Залежність лінійна, тому досить один раз знайти відгук
 * регіону на 1 км³ кожного водосховища (мм/км³). Ряд регіону — SWS(t) = Σᵣ ΔVᵣ(t)·відгукᵣ.
 *
 * <p>Відгуків два:
 * <ul>
 *   <li>прямий — середнє шару по масці регіону (1 км³ / площа регіону для водосховища всередині);</li>
 *   <li>відфільтрований — середнє після шляху даних GRACE ({@link #throughGracePath}), тобто та частка
 *       маси водосховища, яку «бачить» відфільтрований ряд TWSA регіону.</li>
 * </ul>
 * Відфільтрований відгук віднімається від TWSA до множення на k ({@link Gwsa#compute(double[], double,
 * double[], double[], double[], double[])}).
 */
public final class SurfaceWater {

    private SurfaceWater() {
    }

    /** Шар EWH, мм, від 1 км³ води, рівномірно розподіленого по масці водосховища. */
    public static double[][] unitLayer(RegionMask reservoir) {
        double depthMm = KM3_TO_M3 / reservoir.area() * M_TO_MM;
        double[][] fr = reservoir.fractions();
        for (double[] row : fr) {
            for (int j = 0; j < row.length; j++) {
                row[j] *= depthMm;
            }
        }
        return fr;
    }

    /**
     * Поле EWH (мм, без пропусків) після шляху даних GRACE: аналіз до N, C̄ₙₘ = hₙₘ/fₙ, C̄₀₀ = 0, фільтр,
     * синтез з fₙ·βₙ на сітці {@code target} — той самий шлях, що в {@link GainFactors}.
     *
     * @param ewhFactors множники EWH f₀…f_N, мм на одиницю коефіцієнта
     * @param a          велика піввісь (для ваг фільтра Гауса), м
     */
    public static double[][] throughGracePath(double[][] field, GeographicGrid grid, GeographicGrid target,
            FilterChain chain, double[] ewhFactors, double a, int nmax) {
        if (ewhFactors.length < nmax + 1) {
            throw new IllegalArgumentException("Множників EWH менше, ніж N + 1");
        }
        double[] beta = chain.degreeWeights(a, nmax);
        double[] w = new double[nmax + 1];
        for (int n = 0; n <= nmax; n++) {
            w[n] = ewhFactors[n] * beta[n];
        }
        return GainFactors.gracePath(field, grid, target, chain, ewhFactors, w, nmax);
    }

    /**
     * Ряд SWS регіону, мм: Σᵣ ΔVᵣ(t)·відгукᵣ. NaN у ряді будь-якого водосховища дає NaN.
     *
     * @param volumes   ряди ΔV водосховищ, км³ (однакової довжини)
     * @param responses відгуки регіону, мм/км³ (для кожного водосховища з {@code volumes})
     */
    public static double[] regionSeries(Map<Reservoir, double[]> volumes, Map<Reservoir, Double> responses) {
        if (!responses.keySet().containsAll(volumes.keySet())) {
            throw new IllegalArgumentException("Немає відгуку для частини водосховищ");
        }
        int n = volumes.values().stream().mapToInt(v -> v.length).max().orElse(0);
        double[] out = new double[n];
        volumes.forEach((r, v) -> {
            if (v.length != n) {
                throw new IllegalArgumentException("Ряди водосховищ різної довжини");
            }
            double k = responses.get(r);
            for (int t = 0; t < n; t++) {
                out[t] += k * v[t];
            }
        });
        return out;
    }
}
