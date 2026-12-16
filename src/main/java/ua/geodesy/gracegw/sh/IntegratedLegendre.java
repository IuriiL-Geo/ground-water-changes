package ua.geodesy.gracegw.sh;

import static ua.geodesy.gracegw.sh.ShConstants.INTEGRATED_LEGENDRE_EXTRA_NODES;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Інтеграли повністю нормованих функцій Лежандра по смузі кошироти
 * <pre>
 *   ĪP̄nm(θ₁, θ₂) = ∫_{θ₁}^{θ₂} P̄nm(cos θ) sin θ dθ = ∫_{cos θ₂}^{cos θ₁} P̄nm(t) dt
 * </pre>
 * — множник за широтою в аналізі середніх по клітинках (Colombo, 1981, OSU Rep. 310 [перевірити]).
 *
 * <p>Метод: квадратура Гауса–Лежандра за змінною θ усередині смуги, значення P̄nm — зі стійкої
 * {@link NormalizedLegendre} (X-числа). Підінтегральна функція P̄nm(cos θ)·sin θ — тригонометричний
 * поліном степеня ≤ n+1, тож для смуги півширини h після заміни θ = θc + h·x маємо комбінацію
 * e^{ikhx} з k ≤ N+1, і квадратура з K вузлами збігається надекспоненційно, щойно K перевищує
 * ω = (N+1)·h. Вибір K — {@link #defaultNodes(int, double)}. Рекурсій для інтегралів
 * (на кшталт Paul, 1978) не використовуємо: нових джерел нестійкості немає.
 *
 * <p>Безпечний для використання з кількох потоків.
 */
public final class IntegratedLegendre {

    private final NormalizedLegendre legendre;
    private final Map<Integer, GaussLegendreQuadrature> rules = new ConcurrentHashMap<>();

    /**
     * @param maxDegree найбільший степінь N ≥ 0
     */
    public IntegratedLegendre(int maxDegree) {
        legendre = new NormalizedLegendre(maxDegree);
    }

    /** Найбільший степінь N. */
    public int maxDegree() {
        return legendre.maxDegree();
    }

    /**
     * Кількість вузлів квадратури для смуги ширини Δθ: K = ⌈(N+1)·Δθ/2⌉ + запас.
     * Перша частина — «частота» ω = (N+1)·h підінтегральної функції на [−1, 1], після якої похибка
     * Гауса спадає як (e·ω/(8K))^{2K}; запас ({@link ShConstants#INTEGRATED_LEGENDRE_EXTRA_NODES})
     * забезпечує похибку на рівні округлення і для вузьких смуг.
     */
    static int defaultNodes(int maxDegree, double width) {
        return (int) Math.ceil((maxDegree + 1.0) * width / 2.0) + INTEGRATED_LEGENDRE_EXTRA_NODES;
    }

    /**
     * Усі ĪP̄nm(θ₁, θ₂), n ≤ N.
     *
     * @param theta1 менша коширота θ₁ (північна межа), рад, 0 ≤ θ₁ &lt; θ₂
     * @param theta2 більша коширота θ₂ (південна межа), рад, θ₂ ≤ π
     * @param out масив довжиною {@link NormalizedLegendre#size(int)}, індекс {@link NormalizedLegendre#index(int, int)}
     */
    public void integrate(double theta1, double theta2, double[] out) {
        integrate(theta1, theta2, defaultNodes(maxDegree(), theta2 - theta1), out);
    }

    /** Те саме із заданою кількістю вузлів K (для перевірки збіжності). */
    void integrate(double theta1, double theta2, int nodes, double[] out) {
        if (!(theta1 >= 0.0 && theta1 < theta2 && theta2 <= Math.PI)) {
            throw new IllegalArgumentException("Потрібно 0 ≤ θ₁ < θ₂ ≤ π: " + theta1 + ", " + theta2);
        }
        int size = NormalizedLegendre.size(maxDegree());
        if (out.length != size) {
            throw new IllegalArgumentException("Довжина масиву має бути " + size + ", а не " + out.length);
        }
        GaussLegendreQuadrature q = rules.computeIfAbsent(nodes, GaussLegendreQuadrature::new);
        double half = 0.5 * (theta2 - theta1);
        double mid = 0.5 * (theta2 + theta1);
        double[] p = new double[size];
        java.util.Arrays.fill(out, 0.0);
        for (int r = 0; r < q.size(); r++) {
            double theta = mid + half * q.node(r);
            double sinTheta = Math.sin(theta);
            legendre.compute(Math.cos(theta), sinTheta, p);
            // dθ = h·dx; множник sin θ — елемент площі.
            double w = half * q.weight(r) * sinTheta;
            for (int k = 0; k < size; k++) {
                out[k] += w * p[k];
            }
        }
    }
}
