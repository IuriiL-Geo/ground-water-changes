package ua.geodesy.gracegw.sh;

/**
 * Числові константи пакета {@code sh}. Фізичних констант тут немає — лише параметри
 * арифметики та ітераційних алгоритмів.
 */
final class ShConstants {

    private ShConstants() {
    }

    /**
     * Показник основи X-чисел: B = 2^960 (Fukushima, 2012, розд. «X-numbers» [номер рівняння перевірити]).
     * Вибрано так, щоб B^(±1/2) = 2^(±480) і добуток двох нормованих мантис
     * (|x| < 2^480) разом із коефіцієнтом рекурсії не виходив за межі double (2^1023).
     */
    static final int XNUMBER_RADIX_EXPONENT = 960;

    /** B = 2^960. */
    static final double XNUMBER_RADIX = Math.scalb(1.0, XNUMBER_RADIX_EXPONENT);

    /** B⁻¹ = 2^-960. */
    static final double XNUMBER_RADIX_INVERSE = Math.scalb(1.0, -XNUMBER_RADIX_EXPONENT);

    /** B^(1/2) = 2^480 — верхня межа нормованої мантиси (не включно). */
    static final double XNUMBER_SQRT_RADIX = Math.scalb(1.0, XNUMBER_RADIX_EXPONENT / 2);

    /** B^(-1/2) = 2^-480 — нижня межа нормованої мантиси (включно). */
    static final double XNUMBER_SQRT_RADIX_INVERSE = Math.scalb(1.0, -XNUMBER_RADIX_EXPONENT / 2);

    /**
     * Збіжність методу Ньютона для вузлів Гауса–Лежандра: крок, менший за 4 ulp(1),
     * уже не змінює вузол у межах точності double.
     */
    static final double NEWTON_TOLERANCE = 4.0 * Math.ulp(1.0);

    /**
     * Межа кількості ітерацій Ньютона. З наближенням Трікомі збіжність квадратична,
     * зазвичай 3–5 ітерацій; межа — лише захист від зациклення.
     */
    static final int NEWTON_MAX_ITERATIONS = 100;
}
