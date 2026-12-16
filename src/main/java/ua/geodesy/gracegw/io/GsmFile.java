package ua.geodesy.gracegw.io;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import ua.geodesy.gracegw.sh.ShCoefficients;

/**
 * Вміст одного файлу GSM Level-2. Незмінний: {@link #coefficients()} і {@link #sigmas()} повертають копії.
 *
 * @param fileName назва файлу
 * @param centre центр обробки (UTCSR, JPLEM, GFZOP)
 * @param mission місія (GRAC, GRFO)
 * @param product продукт (BA01, BB01)
 * @param release реліз (0600, 0603)
 * @param gm GM із заголовка, м³/с²
 * @param radius a із заголовка, м
 * @param tideSystem система постійного припливу C̄20
 * @param maxDegree степінь із заголовка
 * @param start початок інтервалу осереднення (з колонок дат GRCOF2)
 * @param end кінець інтервалу (виключно)
 * @param midYear середина інтервалу, десятковий рік
 * @param unusedDays дні без даних із заголовка
 * @param coefficients C̄nm, S̄nm (відсутні в файлі — нулі)
 * @param sigmas формальні σ (C — для C̄nm, S — для S̄nm)
 */
public record GsmFile(String fileName, String centre, String mission, String product, String release,
        double gm, double radius, TideSystem tideSystem, int maxDegree,
        LocalDateTime start, LocalDateTime end, double midYear, List<LocalDate> unusedDays,
        ShCoefficients coefficients, ShCoefficients sigmas) {

    public GsmFile {
        unusedDays = List.copyOf(unusedDays);
        coefficients = coefficients.copy();
        sigmas = sigmas.copy();
    }

    /** Копія коефіцієнтів. */
    @Override
    public ShCoefficients coefficients() {
        return coefficients.copy();
    }

    /** Копія сигм. */
    @Override
    public ShCoefficients sigmas() {
        return sigmas.copy();
    }
}
