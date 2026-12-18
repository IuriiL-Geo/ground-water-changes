package ua.geodesy.gracegw.corr;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import ua.geodesy.gracegw.corr.MonthlySelection.OverlapPolicy;
import ua.geodesy.gracegw.io.GsmFile;
import ua.geodesy.gracegw.sh.ShCoefficients;

/**
 * Ряд аномалій коефіцієнтів одного центру й продукту з усіма поправками {@code corr}, у порядку:
 * <ol>
 *   <li>C̄20, C̄30 з TN-14 і степінь 1 з TN-13 ({@link LowDegreeReplacement}); місяці без запису TN
 *       виключаються із записом у журнал;</li>
 *   <li>призначення календарних місяців ({@link MonthlySelection});</li>
 *   <li>вилучення тренду GIA ({@link GiaCorrection}), якщо модель задана;</li>
 *   <li>віднімання середнього поля за опорний період ({@link MeanField}).</li>
 * </ol>
 * Коефіцієнти підсилення і фільтри сюди не входять: вони залежать від синтезу.
 */
public final class CorrectedSeries {

    /**
     * Місяць ряду.
     *
     * @param month календарний місяць
     * @param start початок інтервалу осереднення (найраніший, якщо розв'язків кілька)
     * @param end кінець інтервалу
     * @param midYear середина, десятковий рік (середнє, якщо розв'язків кілька)
     * @param fileNames файли GSM
     * @param anomalies аномалії ΔC̄nm, ΔS̄nm
     */
    public record Month(YearMonth month, LocalDateTime start, LocalDateTime end, double midYear,
            List<String> fileNames, ShCoefficients anomalies) {
        public Month {
            fileNames = List.copyOf(fileNames);
            anomalies = anomalies.copy();
        }

        @Override
        public ShCoefficients anomalies() {
            return anomalies.copy();
        }
    }

    /**
     * @param months місяці за зростанням
     * @param meanField середнє поле опорного періоду (з поправками)
     * @param gm GM файлів GSM
     * @param radius a файлів GSM
     * @param giaEpoch епоха t₀ поправки GIA (середина опорного періоду; на результат не впливає)
     * @param log журнал: виключені місяці, перенесення, відкинуті розв'язки
     */
    public record Series(List<Month> months, ShCoefficients meanField, double gm, double radius, double giaEpoch,
            List<String> log) {
        public Series {
            months = List.copyOf(months);
            log = List.copyOf(log);
        }
    }

    private CorrectedSeries() {
    }

    /** Виправлений, але ще не призначений місяцю розв'язок. */
    private record Corrected(GsmFile file, ShCoefficients coefficients) {
    }

    /**
     * @param files файли GSM одного центру й продукту (будь-який порядок)
     * @param gia модель GIA або null — без поправки GIA
     */
    public static Series build(List<GsmFile> files, LowDegreeReplacement lowDegree, GiaModel gia,
            ReferencePeriod ref, OverlapPolicy policy) {
        if (files.isEmpty()) {
            throw new IllegalArgumentException("Немає файлів GSM");
        }
        GsmFile first = files.get(0);
        for (GsmFile f : files) {
            if (!f.centre().equals(first.centre()) || !f.product().equals(first.product())
                    || f.maxDegree() != first.maxDegree() || f.gm() != first.gm() || f.radius() != first.radius()) {
                throw new IllegalArgumentException("Файли різних центрів, продуктів або сталих: "
                        + first.fileName() + " і " + f.fileName());
            }
        }
        List<String> log = new ArrayList<>();
        List<Corrected> corrected = new ArrayList<>();
        for (GsmFile f : files) {
            try {
                corrected.add(new Corrected(f, lowDegree.apply(f).coefficients()));
            } catch (MissingTechnicalNoteException e) {
                log.add("виключено: " + e.getMessage());
            }
        }
        var assigned = MonthlySelection.assign(corrected, c -> c.file().start(), c -> c.file().end(),
                c -> c.file().fileName(), policy);
        double epoch = (ref.startYear() + ref.endYear()) / 2;
        ShCoefficients rates = gia == null ? null : gia.ratesFor(first.gm(), first.radius(), first.maxDegree());
        List<ShCoefficients> values = new ArrayList<>();
        double[] mid = new double[assigned.size()];
        for (int k = 0; k < assigned.size(); k++) {
            var m = assigned.get(k);
            if (!m.note().isEmpty()) {
                log.add(m.note());
            }
            int count = m.solutions().size();
            ShCoefficients sum = new ShCoefficients(first.maxDegree());
            double t = 0;
            for (Corrected c : m.solutions()) {
                ShCoefficients x = c.coefficients();
                if (rates != null) {
                    x = GiaCorrection.remove(x, rates, c.file().midYear(), epoch);
                }
                sum = MeanField.subtract(sum, x, -1.0 / count);
                t += c.file().midYear() / count;
            }
            values.add(sum);
            mid[k] = t;
        }
        ShCoefficients mean = MeanField.of(values, mid, ref);
        List<ShCoefficients> anomalies = MeanField.anomalies(values, mean);
        List<Month> months = new ArrayList<>();
        for (int k = 0; k < assigned.size(); k++) {
            var m = assigned.get(k);
            LocalDateTime start = m.solutions().stream().map(c -> c.file().start()).min(LocalDateTime::compareTo)
                    .orElseThrow();
            LocalDateTime end = m.solutions().stream().map(c -> c.file().end()).max(LocalDateTime::compareTo)
                    .orElseThrow();
            months.add(new Month(m.month(), start, end, mid[k],
                    m.solutions().stream().map(c -> c.file().fileName()).toList(), anomalies.get(k)));
        }
        return new Series(months, mean, first.gm(), first.radius(), epoch, log);
    }
}
