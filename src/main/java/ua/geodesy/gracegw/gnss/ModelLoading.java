package ua.geodesy.gracegw.gnss;

import ua.geodesy.gracegw.corr.LoadFactors;
import ua.geodesy.gracegw.corr.LoveNumbers;
import ua.geodesy.gracegw.sh.GeographicGrid;
import ua.geodesy.gracegw.sh.ShAnalysis;
import ua.geodesy.gracegw.sh.ShCoefficients;
import ua.geodesy.gracegw.sh.ShSynthesis;

/**
 * Прогноз зміщень станцій за сіткою запасів води моделі суші (EWH, мм):
 * <ol>
 *   <li>аналіз середніх по клітинках до степеня N ({@link ShAnalysis#blockMeans}); NaN (океан, лід, поза
 *       сіткою) — нуль, тобто перерозподіл маси в океані не враховано: hₙₘ, мм;</li>
 *   <li>коефіцієнти Стокса ΔC̄nm = hₙₘ/fₙ, fₙ — множник EWH ({@link LoadFactors#ewhMillimetres}, Wahr et al.,
 *       1998, рівн. 14 [перевірити]);</li>
 *   <li>синтез зміщення з uₙ = a·h′ₙ/(1+k′ₙ) ({@link LoadPrediction}).</li>
 * </ol>
 * Кроки 2–3 зведено до однієї ваги uₙ/fₙ = 3ρw h′ₙ/(ρe(2n+1)) (той самий шлях, що в {@link
 * ua.geodesy.gracegw.hydro.GainFactors}, без фільтра). Степінь 0 — нуль (маса зберігається), степінь 1 лишається
 * (система CF).
 */
public final class ModelLoading {

    private final int nmax;
    private final double[] weights;

    /**
     * @param love числа Лява (система CF), ті самі для EWH і зміщення
     * @param a радіус, м (як для GRACE)
     * @param nmax степінь аналізу
     */
    public ModelLoading(LoveNumbers love, double a, int nmax) {
        this.nmax = nmax;
        double[] f = LoadFactors.ewhMillimetres(love, a);
        double[] u = LoadFactors.displacementMillimetres(love, a);
        if (nmax >= u.length) {
            throw new IllegalArgumentException("Чисел Лява до степеня " + (u.length - 1) + ", потрібно " + nmax);
        }
        weights = new double[nmax + 1];
        for (int n = 1; n <= nmax; n++) {
            weights[n] = u[n] / f[n];
        }
    }

    /**
     * Зміщення в станціях від поля EWH, мм (повне поле; аномалії — відніманням опорного середнього після).
     *
     * @param ewhMm поле {@code [nlat][nlon]} на регулярній сітці; NaN — без навантаження
     */
    public double[] stations(double[][] ewhMm, GeographicGrid grid, double[] latDeg, double[] lonDeg) {
        double[][] filled = new double[ewhMm.length][];
        for (int i = 0; i < ewhMm.length; i++) {
            filled[i] = ewhMm[i].clone();
            for (int j = 0; j < filled[i].length; j++) {
                if (Double.isNaN(filled[i][j])) {
                    filled[i][j] = 0.0;
                }
            }
        }
        ShCoefficients h = ShAnalysis.blockMeans(filled, grid, nmax);
        return ShSynthesis.points(h, weights, latDeg, lonDeg);
    }
}
