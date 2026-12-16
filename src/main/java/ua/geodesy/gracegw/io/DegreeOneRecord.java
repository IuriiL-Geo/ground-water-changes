package ua.geodesy.gracegw.io;

import java.time.LocalDateTime;

/**
 * Один місяць TN-13: коефіцієнти степеня 1 (рух геоцентра), повністю нормовані. Значення — аномалії
 * відносно GGM05C; їх додають до GSM для n ≥ 2 (TN-13, розд. DESCRIPTION і SPECIAL NOTES).
 *
 * @param start початок інтервалу
 * @param end кінець інтервалу (виключно)
 * @param midYear середина, десятковий рік
 */
public record DegreeOneRecord(LocalDateTime start, LocalDateTime end, double midYear,
        double c10, double c11, double s11, double sigmaC10, double sigmaC11, double sigmaS11) {
}
