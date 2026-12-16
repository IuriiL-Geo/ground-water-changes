package ua.geodesy.gracegw.io;

import java.time.LocalDateTime;

/**
 * Один інтервал TN-14: C̄20 і C̄30 з лазерної локації (zero tide), повністю нормовані, для заміни в GSM.
 * C̄30 і σC30 — NaN до MJD 55987 (TN-14 їх не подає).
 *
 * @param mjdStart MJD початку
 * @param mjdEnd MJD кінця (виключно; збігається з кінцем GSM JPL)
 * @param start початок інтервалу
 * @param end кінець інтервалу (виключно)
 * @param midYear середина, десятковий рік
 * @param sigmaC20 σ C̄20, безрозмірна (у файлі — в одиницях 10⁻¹⁰)
 * @param sigmaC30 σ C̄30, безрозмірна
 */
public record LowDegreeRecord(double mjdStart, double mjdEnd, LocalDateTime start, LocalDateTime end,
        double midYear, double c20, double sigmaC20, double c30, double sigmaC30) {
}
