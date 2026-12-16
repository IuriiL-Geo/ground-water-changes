package ua.geodesy.gracegw.io;

import java.util.Locale;

/**
 * Система постійного припливу, у якій подано C̄20 (IERS Conventions 2010, розд. 6.2.2 [перевірити]).
 *
 * <p>Відповідність прапорцю {@code permanent_tide_flag} заголовка GSM:
 * {@code inclusive} — постійний приплив включено, тобто zero tide; {@code exclusive} — tide free.
 * Перевірено на файлах RL06.3 за жовтень 2026 р.: C̄20 CSR (inclusive) − C̄20 GFZ (exclusive) ≈ −4,12·10⁻⁹,
 * що відповідає різниці zero tide − tide free ≈ −4,2·10⁻⁹ (IERS Conventions 2010, рівн. 6.14 [перевірити]),
 * а не mean tide (≈ −1,4·10⁻⁸). TN-14 подає C̄20 теж у zero tide.
 *
 * <p>Перерахунок між системами в {@code io} не робимо: після заміни C̄20 на значення TN-14 і віднімання
 * середнього поля того самого центру різниця зникає.
 */
public enum TideSystem {
    /** Zero tide: прапорець {@code inclusive}. */
    ZERO_TIDE,
    /** Tide free: прапорець {@code exclusive}. */
    TIDE_FREE,
    /** Прапорець відсутній або нерозпізнаний. */
    UNKNOWN;

    /** Розбір значення {@code permanent_tide_flag}. */
    static TideSystem fromFlag(String flag) {
        if (flag == null) {
            return UNKNOWN;
        }
        String f = flag.trim().toLowerCase(Locale.ROOT);
        if (f.startsWith("inclusive") || f.startsWith("zero")) {
            return ZERO_TIDE;
        }
        if (f.startsWith("exclusive") || f.startsWith("tide free") || f.startsWith("tide_free")) {
            return TIDE_FREE;
        }
        return UNKNOWN;
    }
}
