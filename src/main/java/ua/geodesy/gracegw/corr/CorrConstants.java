package ua.geodesy.gracegw.corr;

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
}
