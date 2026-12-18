package ua.geodesy.gracegw.gnss;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import ua.geodesy.gracegw.stats.Correlation;
import ua.geodesy.gracegw.stats.HarmonicFit;
import ua.geodesy.gracegw.stats.Seasonal;

/**
 * Порівняння місячного ряду ГНСС (після вилучення атмосфери й океану) з прогнозом гідрологічного
 * навантаження на спільних місяцях:
 * <ul>
 *   <li>річні амплітуди й фази обох рядів ({@link HarmonicFit}: зсув, тренд, річна, піврічна), відношення
 *       амплітуд A_прогн/A_ГНСС і різниця фаз φ_ГНСС − φ_прогн (додатна — максимум ГНСС пізніше);</li>
 *   <li>зменшення річної амплітуди (A_ГНСС − A_ГНСС−прогн)/A_ГНСС·100 % (Forostyna et al., 2026, Геофіз. журн.
 *       48(5), розд. «Research object and methods»);</li>
 *   <li>зменшення WRMS (1 − WRMS(ГНСС − прогн)/WRMS(ГНСС))·100 % після вилучення лінійного тренду з кожного ряду
 *       (van Dam et al., 2007 [рівн. перевірити]; Forostyna et al., 2026 — та сама формула для RMS);</li>
 *   <li>кореляції без тренду і без тренду та середнього сезонного ходу ({@link Correlation#pearson}).</li>
 * </ul>
 * Тренд вилучається, бо ГНСС містить тектоніку й GIA, яких у прогнозі немає.
 */
public final class Comparison {

    private Comparison() {
    }

    /**
     * @param months кількість спільних місяців
     * @param gnss річна гармоніка ГНСС
     * @param prediction річна гармоніка прогнозу
     * @param amplitudeRatio A_прогн / A_ГНСС
     * @param phaseDifferenceDays φ_ГНСС − φ_прогн, доби, (−182,6; 182,6]
     * @param annualAmplitudeReductionPct зменшення річної амплітуди, %
     * @param wrmsReductionPct зменшення WRMS без тренду, %
     * @param rDetrended кореляція без тренду
     * @param rDeseasoned кореляція без тренду і середнього сезонного ходу
     * @param gnssTrend тренд ГНСС, мм/рік
     * @param predictionTrend тренд прогнозу, мм/рік
     */
    public record Metrics(int months, HarmonicFit.Harmonic gnss, HarmonicFit.Harmonic prediction,
            double amplitudeRatio, double phaseDifferenceDays, double annualAmplitudeReductionPct,
            double wrmsReductionPct, Correlation.Result rDetrendedResult, Correlation.Result rDeseasonedResult,
            double gnssTrend, double predictionTrend) {

        public double rDetrended() {
            return rDetrendedResult.r();
        }

        public double rDeseasoned() {
            return rDeseasonedResult.r();
        }
    }

    /**
     * @param months місяці (неперервна вісь)
     * @param t середини місяців, десятковий рік
     * @param gnss ГНСС, мм (NaN — пропуск)
     * @param prediction прогноз, мм (NaN — пропуск)
     * @param tRef опорна епоха тренду
     */
    public static Metrics compare(List<YearMonth> months, double[] t, double[] gnss, double[] prediction,
            double tRef) {
        if (months.size() != t.length || t.length != gnss.length || gnss.length != prediction.length) {
            throw new IllegalArgumentException("довжини рядів різні");
        }
        int n = gnss.length;
        double[] g = new double[n];
        double[] p = new double[n];
        double[] c = new double[n];
        int used = 0;
        for (int i = 0; i < n; i++) {
            boolean ok = !Double.isNaN(gnss[i]) && !Double.isNaN(prediction[i]);
            g[i] = ok ? gnss[i] : Double.NaN;
            p[i] = ok ? prediction[i] : Double.NaN;
            c[i] = ok ? gnss[i] - prediction[i] : Double.NaN;
            used += ok ? 1 : 0;
        }
        double[] none = new double[0];
        HarmonicFit.Result fg = HarmonicFit.fit(t, g, null, tRef, true, none);
        HarmonicFit.Result fp = HarmonicFit.fit(t, p, null, tRef, true, none);
        HarmonicFit.Result fc = HarmonicFit.fit(t, c, null, tRef, true, none);

        double ratio = fp.annual().amplitude() / fg.annual().amplitude();
        double dphi = wrapDays(fg.annual().phaseDays() - fp.annual().phaseDays());
        double ampRed = (fg.annual().amplitude() - fc.annual().amplitude()) / fg.annual().amplitude()
                * GnssConstants.PERCENT;

        double[] gd = Seasonal.removeTrend(t, g);
        double[] pd = Seasonal.removeTrend(t, p);
        double[] cd = Seasonal.removeTrend(t, c);
        double wg = HarmonicFit.wrms(gd, null);
        double wc = HarmonicFit.wrms(cd, null);
        double wrmsRed = (1.0 - wc / wg) * GnssConstants.PERCENT;

        Correlation.Result rdt = Correlation.pearson(months, gd, pd);
        Correlation.Result rds = Correlation.pearson(months, Seasonal.removeClimatology(months, gd),
                Seasonal.removeClimatology(months, pd));
        return new Metrics(used, fg.annual(), fp.annual(), ratio, dphi, ampRed, wrmsRed, rdt, rds, fg.trend(),
                fp.trend());
    }

    /** Різниця фаз, доби, у (−P/2, P/2], P = 365,25. */
    static double wrapDays(double d) {
        double p = HarmonicFit.DAYS_PER_YEAR;
        double x = d % p;
        if (x > p / 2) {
            x -= p;
        } else if (x <= -p / 2) {
            x += p;
        }
        return x;
    }

    /** Значення ряду на осі {@code want} (NaN, де місяця немає). */
    public static double[] aligned(List<YearMonth> have, double[] values, List<YearMonth> want) {
        List<YearMonth> h = new ArrayList<>(have);
        double[] out = new double[want.size()];
        for (int i = 0; i < want.size(); i++) {
            int k = h.indexOf(want.get(i));
            out[i] = k < 0 ? Double.NaN : values[k];
        }
        return out;
    }
}
