package ua.geodesy.gracegw.io;

import java.time.LocalDateTime;

/** Константи форматів вхідних файлів і часових шкал. */
final class IoConstants {

    private IoConstants() {
    }

    /** Початок відліку модифікованої юліанської дати: MJD 0 = 1858-11-17 00:00 UTC (MJD = JD − 2 400 000,5). */
    static final LocalDateTime MJD_EPOCH = LocalDateTime.of(1858, 11, 17, 0, 0);

    /** Секунд у добі (шкала UTC без урахування високосних секунд — для середин місячних інтервалів неістотно). */
    static final double SECONDS_PER_DAY = 86_400.0;

    /** Ключ рядка коефіцієнтів у файлах GSM і TN-13 (GRACE L2 Handbook, формат GRCOF2). */
    static final String GRCOF2 = "GRCOF2";

    /** Сигми C20 і C30 у TN-14 подано в одиницях 10⁻¹⁰ (заголовок TN-14, колонки 5 і 8). */
    static final double TN14_SIGMA_SCALE = 1e-10;

    /** Рядок, що завершує заголовок TN-13 (порівняння без урахування регістру, за початком рядка). */
    static final String TN13_END_OF_HEADER = "end of header";

    /** Рядок, після якого в TN-14 починаються дані. */
    static final String TN14_END_OF_HEADER = "Product:";

    /** Найменша кількість полів рядка GRCOF2: ключ, n, m, C, S, σC, σS, початок, кінець. */
    static final int GRCOF2_MIN_FIELDS = 9;

    /** Кількість полів рядка даних TN-14 (формат F7.1,F10.4,E22.13,2F8.4,E22.13,2F8.4,F8.1,F10.4). */
    static final int TN14_FIELDS = 10;
}
