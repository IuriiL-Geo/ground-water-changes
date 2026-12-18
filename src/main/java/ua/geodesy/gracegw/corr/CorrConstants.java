package ua.geodesy.gracegw.corr;

import java.time.LocalDate;

/** Константи пакета {@code corr} з поясненнями. */
final class CorrConstants {

    private CorrConstants() {
    }

    /**
     * Найбільше |k′1|, за якого таблиця вважається поданою в системі центра мас твердої Землі (CE), де
     * k′1 = 0 за означенням (Blewitt, 2003, розд. 3 [перевірити]). У всіх трьох таблицях k′1 записано як
     * точний нуль; допуск лише відсікає шум запису.
     */
    static final double LOVE_CE_K1_TOLERANCE = 1e-12;

    /** Зсув α для системи центра мас системи Земля + навантаження (CM): α = 1 (Blewitt, 2003 [перевірити]). */
    static final double FRAME_CM_ALPHA = 1.0;

    /**
     * Знаменник у зсуві для системи центра фігури поверхні (CF): α = (h′1 + 2 l′1)/3 (Blewitt, 2003 [перевірити]);
     * у CF вертикальні й горизонтальні зміщення степеня 1 урівноважені: h′1 + 2 l′1 = 0.
     */
    static final double FRAME_CF_DIVISOR = 3.0;

    /** Множник при l′1 у зсуві для CF. */
    static final double FRAME_CF_L_WEIGHT = 2.0;

    /** Позначення місії GRACE у назвах і заголовках файлів GSM. */
    static final String MISSION_GRACE = "GRAC";

    /** Позначення місії GRACE-FO. */
    static final String MISSION_GRACE_FO = "GRFO";

    /**
     * Перший місяць GRACE, у якому C̄30 замінюють значенням TN-14: серпень 2016 р., після вимкнення
     * акселерометра GRACE-B, коли якість C̄30 GRACE погіршилася (Loomis et al., 2020, Geophys. Res. Lett. 47,
     * e2019GL085488 [перевірити розділ]). Для GRACE-FO C̄30 замінюють завжди.
     */
    static final LocalDate GRACE_C30_REPLACEMENT_START = LocalDate.of(2016, 8, 1);

    /**
     * Найменша частка інтервалу GSM, яку має покривати запис TN-13 або TN-14, щоб вважатися записом того
     * самого місяця. На всіх 1565 файлах GSM (18.12.2026) найменше перекриття з TN-14 — 0,87, з TN-13 — 1,0,
     * а друге за величиною — не більше 0,63; поріг 0,5 відсікає сусідній місяць.
     */
    static final double TN_MIN_OVERLAP_FRACTION = 0.5;
}
