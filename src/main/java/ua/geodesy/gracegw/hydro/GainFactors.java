package ua.geodesy.gracegw.hydro;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import ua.geodesy.gracegw.corr.MasconGain;
import ua.geodesy.gracegw.corr.ReferencePeriod;
import ua.geodesy.gracegw.filter.FilterChain;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ua.geodesy.gracegw.sh.ShAnalysis;
import ua.geodesy.gracegw.sh.ShCoefficients;
import ua.geodesy.gracegw.sh.ShSynthesis;

/**
 * Коефіцієнти підсилення за моделлю суші (Landerer &amp; Swenson, 2012, рівн. 1): k = Σxy/Σx², де y — аномалія
 * модельної TWS без згладжування, x — та сама аномалія після шляху даних GRACE. Шлях моделі повторює
 * обробку GSM:
 * <ol>
 *   <li>аналіз середніх по клітинках до степеня N ({@link ShAnalysis#blockMeans}; поза сіткою і в клітинках
 *       без даних — нуль): коефіцієнти EWH hₙₘ, мм;</li>
 *   <li>перехід до коефіцієнтів Стокса: C̄ₙₘ = hₙₘ/fₙ (fₙ — множник EWH, ті самі числа Лява, що для GRACE);
 *       C̄₀₀ = 0, бо в аномаліях GRACE маса Землі зберігається; степінь 1 лишається, бо в дані його додано
 *       з TN-13;</li>
 *   <li>той самий {@link FilterChain} (декореляція, DDK) і синтез з вагами fₙ·βₙ на сітці результату.</li>
 * </ol>
 * Для регіону y — середнє по масці на сітці моделі, x — середнє по масці на сітці результату; для клітинки
 * сітки результату y — значення клітинки моделі, що містить її центр. Аномалії — відносно опорного періоду.
 * Обидва ряди лінійні щодо поля, тож можна осереднювати повні поля, а аномалії брати наприкінці.
 */
public final class GainFactors {

    /** Результат: десяткові роки, k регіонів, аномалії y і x регіонів, поклітинні k на сітці результату. */
    public record Result(double[] decimalYears, Map<String, Double> regionGain, Map<String, double[]> truth,
            Map<String, double[]> filtered, double[][] cellGain) {
    }

    private final GeographicGrid modelGrid;
    private final GeographicGrid target;
    private final Map<String, RegionMask> modelMasks;
    private final Map<String, RegionMask> targetMasks;
    private final FilterChain chain;
    private final double[] f;
    private final double[] synthWeights;
    private final int nmax;
    private final int[] rowOf;
    private final int[] colOf;

    private final List<Double> years = new ArrayList<>();
    private final Map<String, List<Double>> truth = new LinkedHashMap<>();
    private final Map<String, List<Double>> filtered = new LinkedHashMap<>();
    private final List<double[][]> cellTruth = new ArrayList<>();
    private final List<double[][]> cellFiltered = new ArrayList<>();

    /**
     * @param modelGrid регулярна сітка моделі (для GLDAS — глобальна)
     * @param target регулярна сітка результату (як у синтезі GRACE)
     * @param modelMasks маски регіонів на сітці моделі
     * @param targetMasks ті самі регіони на сітці результату (ті самі ключі)
     * @param chain фільтр даних GRACE
     * @param ewhFactors множники EWH f₀…f_N, мм на одиницю коефіцієнта
     * @param a велика піввісь (для ваг Гауса), м
     * @param nmax степінь N
     */
    public GainFactors(GeographicGrid modelGrid, GeographicGrid target, Map<String, RegionMask> modelMasks,
            Map<String, RegionMask> targetMasks, FilterChain chain, double[] ewhFactors, double a, int nmax) {
        if (!modelMasks.keySet().equals(targetMasks.keySet())) {
            throw new IllegalArgumentException("Маски моделі й результату мають різні ключі");
        }
        if (ewhFactors.length < nmax + 1) {
            throw new IllegalArgumentException("Множників EWH менше, ніж N + 1");
        }
        this.modelGrid = modelGrid;
        this.target = target;
        this.modelMasks = new LinkedHashMap<>(modelMasks);
        this.targetMasks = new LinkedHashMap<>(targetMasks);
        this.chain = chain;
        this.f = ewhFactors.clone();
        this.nmax = nmax;
        double[] beta = chain.degreeWeights(a, nmax);
        synthWeights = new double[nmax + 1];
        for (int n = 0; n <= nmax; n++) {
            synthWeights[n] = f[n] * beta[n];
        }
        modelMasks.keySet().forEach(k -> {
            truth.put(k, new ArrayList<>());
            filtered.put(k, new ArrayList<>());
        });
        rowOf = new int[target.nlat()];
        colOf = new int[target.nlon()];
        for (int i = 0; i < rowOf.length; i++) {
            rowOf[i] = cell(target.latitude(i), modelGrid.nlat(), modelGrid::latSouthBound, modelGrid::latNorthBound);
        }
        for (int j = 0; j < colOf.length; j++) {
            double lon = target.longitude(j);
            double w = modelGrid.lonWestBound(0);
            double x = w + ((lon - w) % 360 + 360) % 360;
            colOf[j] = cell(x, modelGrid.nlon(), modelGrid::lonWestBound, modelGrid::lonEastBound);
        }
    }

    /** Індекс клітинки, що містить x, або −1. */
    private static int cell(double x, int n, java.util.function.IntToDoubleFunction lo,
            java.util.function.IntToDoubleFunction hi) {
        for (int k = 0; k < n; k++) {
            if (x >= lo.applyAsDouble(k) && x < hi.applyAsDouble(k)) {
                return k;
            }
        }
        return -1;
    }

    /** Додає місяць: повне поле TWS моделі на її сітці, мм (NaN — немає даних). */
    public void add(double decimalYear, double[][] field) {
        double[][] filled = new double[field.length][];
        for (int i = 0; i < field.length; i++) {
            filled[i] = field[i].clone();
            for (int j = 0; j < filled[i].length; j++) {
                if (Double.isNaN(filled[i][j])) {
                    filled[i][j] = 0.0;
                }
            }
        }
        double[][] x = gracePath(filled, modelGrid, target, chain, f, synthWeights, nmax);

        years.add(decimalYear);
        modelMasks.forEach((k, m) -> truth.get(k).add(m.mean(field)));
        targetMasks.forEach((k, m) -> filtered.get(k).add(m.mean(x)));
        double[][] y = new double[target.nlat()][target.nlon()];
        for (int i = 0; i < y.length; i++) {
            for (int j = 0; j < y[i].length; j++) {
                y[i][j] = rowOf[i] < 0 || colOf[j] < 0 ? Double.NaN : field[rowOf[i]][colOf[j]];
            }
        }
        cellTruth.add(y);
        cellFiltered.add(x);
    }

    /**
     * Коефіцієнти за накопиченими місяцями.
     *
     * @throws IllegalStateException якщо в опорному періоді немає місяців
     */
    public Result result(ReferencePeriod ref) {
        double[] t = years.stream().mapToDouble(Double::doubleValue).toArray();
        boolean any = false;
        for (double v : t) {
            any |= ref.contains(v);
        }
        if (!any) {
            throw new IllegalStateException("Немає місяців в опорному періоді " + ref);
        }
        Map<String, Double> gain = new LinkedHashMap<>();
        Map<String, double[]> ya = new LinkedHashMap<>();
        Map<String, double[]> xa = new LinkedHashMap<>();
        for (String k : truth.keySet()) {
            double[] y = ModelStorage.minusReferenceMean(toArray(truth.get(k)), t, ref);
            double[] x = ModelStorage.minusReferenceMean(toArray(filtered.get(k)), t, ref);
            ya.put(k, y);
            xa.put(k, x);
            gain.put(k, estimate(y, x));
        }
        int nt = t.length;
        double[][] cg = new double[target.nlat()][target.nlon()];
        double[] y = new double[nt];
        double[] x = new double[nt];
        for (int i = 0; i < cg.length; i++) {
            for (int j = 0; j < cg[i].length; j++) {
                for (int k = 0; k < nt; k++) {
                    y[k] = cellTruth.get(k)[i][j];
                    x[k] = cellFiltered.get(k)[i][j];
                }
                cg[i][j] = estimate(ModelStorage.minusReferenceMean(y, t, ref),
                        ModelStorage.minusReferenceMean(x, t, ref));
            }
        }
        return new Result(t, Collections.unmodifiableMap(gain), Collections.unmodifiableMap(ya),
                Collections.unmodifiableMap(xa), cg);
    }

    /**
     * Шлях даних GRACE для поля EWH без пропусків: аналіз середніх по клітинках до N, коефіцієнти Стокса
     * C̄ₙₘ = hₙₘ/fₙ з C̄₀₀ = 0 (степінь 1 лишається), фільтр і синтез з вагами fₙ·βₙ на сітці {@code target}.
     */
    static double[][] gracePath(double[][] field, GeographicGrid grid, GeographicGrid target, FilterChain chain,
            double[] f, double[] synthWeights, int nmax) {
        ShCoefficients h = ShAnalysis.blockMeans(field, grid, nmax);
        ShCoefficients stokes = new ShCoefficients(nmax);
        for (int n = 1; n <= nmax; n++) {
            for (int m = 0; m <= n; m++) {
                stokes.setC(n, m, h.c(n, m) / f[n]);
                if (m > 0) {
                    stokes.setS(n, m, h.s(n, m) / f[n]);
                }
            }
        }
        return ShSynthesis.grid(chain.apply(stokes), synthWeights, target);
    }

    /** k за місяцями без NaN; NaN, якщо даних немає. */
    private static double estimate(double[] y, double[] x) {
        int n = 0;
        for (int k = 0; k < y.length; k++) {
            if (!Double.isNaN(y[k]) && !Double.isNaN(x[k])) {
                n++;
            }
        }
        if (n == 0) {
            return Double.NaN;
        }
        double[] yy = new double[n];
        double[] xx = new double[n];
        int i = 0;
        for (int k = 0; k < y.length; k++) {
            if (!Double.isNaN(y[k]) && !Double.isNaN(x[k])) {
                yy[i] = y[k];
                xx[i++] = x[k];
            }
        }
        return MasconGain.estimate(yy, xx);
    }

    private static double[] toArray(List<Double> v) {
        return v.stream().mapToDouble(Double::doubleValue).toArray();
    }
}
