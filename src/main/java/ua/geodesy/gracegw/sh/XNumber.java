package ua.geodesy.gracegw.sh;

import static ua.geodesy.gracegw.sh.ShConstants.XNUMBER_RADIX;
import static ua.geodesy.gracegw.sh.ShConstants.XNUMBER_RADIX_EXPONENT;
import static ua.geodesy.gracegw.sh.ShConstants.XNUMBER_RADIX_INVERSE;
import static ua.geodesy.gracegw.sh.ShConstants.XNUMBER_SQRT_RADIX;
import static ua.geodesy.gracegw.sh.ShConstants.XNUMBER_SQRT_RADIX_INVERSE;

/**
 * X-число — double з додатковим цілим показником: значення x·B^e, B = 2^960
 * (Fukushima, 2012, J. Geod. 86:271–285; операції xnorm, xlsum2, x2f [номери рівнянь перевірити]).
 *
 * <p>Нормована форма: |x| ∈ [B^(-1/2), B^(1/2)) або x = 0 (тоді e = 0).
 * Об'єкт змінюваний, щоб у циклах рекурсії не створювати нових об'єктів.
 */
final class XNumber {

    /** Мантиса. */
    double x;
    /** Показник за основою B. */
    int e;

    /** Задає значення x·B^e і нормалізує. */
    void set(double x, int e) {
        this.x = x;
        this.e = e;
        normalize();
    }

    /** Нормалізація (xnorm у Fukushima, 2012). */
    void normalize() {
        if (x == 0.0 || !Double.isFinite(x)) {
            if (x == 0.0) {
                e = 0;
            }
            return;
        }
        double w = Math.abs(x);
        while (w >= XNUMBER_SQRT_RADIX) {
            x *= XNUMBER_RADIX_INVERSE;
            e++;
            w = Math.abs(x);
        }
        while (w < XNUMBER_SQRT_RADIX_INVERSE) {
            x *= XNUMBER_RADIX;
            e--;
            w = Math.abs(x);
        }
    }

    /** Множення на звичайне число f з нормалізацією. */
    void multiply(double f) {
        x *= f;
        normalize();
    }

    /** Копіює значення іншого X-числа. */
    void copyFrom(XNumber other) {
        x = other.x;
        e = other.e;
    }

    /**
     * z = f·p + g·q (xlsum2 у Fukushima, 2012). Якщо показники різняться більш ніж на 1,
     * менший доданок відносно менший за B⁻¹ ≈ 10⁻²⁸⁹ і відкидається.
     * Допускається, що z — той самий об'єкт, що p або q.
     */
    static void linearCombination(double f, XNumber p, double g, XNumber q, XNumber z) {
        double fx = f * p.x;
        double gy = g * q.x;
        double zx;
        int ze;
        if (fx == 0.0) {
            zx = gy;
            ze = q.e;
        } else if (gy == 0.0) {
            zx = fx;
            ze = p.e;
        } else {
            int d = p.e - q.e;
            if (d == 0) {
                zx = fx + gy;
                ze = p.e;
            } else if (d == 1) {
                zx = fx + gy * XNUMBER_RADIX_INVERSE;
                ze = p.e;
            } else if (d == -1) {
                zx = gy + fx * XNUMBER_RADIX_INVERSE;
                ze = q.e;
            } else if (d > 1) {
                zx = fx;
                ze = p.e;
            } else {
                zx = gy;
                ze = q.e;
            }
        }
        z.x = zx;
        z.e = ze;
        z.normalize();
    }

    /**
     * Перетворення у double (x2f у Fukushima, 2012). Значення, менші за найменше
     * представне в double, дають 0; більші за найбільше — ±∞.
     */
    double toDouble() {
        if (e == 0) {
            return x;
        }
        if (e < -1) {
            // |x·B^e| < 2^480·2^-1920 = 2^-1440 — нижче за піднормальні числа double.
            return 0.0;
        }
        if (e > 1) {
            return Math.copySign(Double.POSITIVE_INFINITY, x);
        }
        return Math.scalb(x, XNUMBER_RADIX_EXPONENT * e);
    }
}
