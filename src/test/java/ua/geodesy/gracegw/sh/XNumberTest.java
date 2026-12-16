package ua.geodesy.gracegw.sh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Тести арифметики X-чисел (Fukushima, 2012): значення x·B^e, B = 2^960. */
class XNumberTest {

    private static final int RADIX_EXPONENT = ShConstants.XNUMBER_RADIX_EXPONENT;

    private static boolean isNormalized(XNumber z) {
        double w = Math.abs(z.x);
        return z.x == 0.0 || (w >= ShConstants.XNUMBER_SQRT_RADIX_INVERSE && w < ShConstants.XNUMBER_SQRT_RADIX);
    }

    @Test
    void normalizationOfLargeAndSmallValues() {
        XNumber z = new XNumber();
        z.set(Math.scalb(1.0, 600), 0);
        assertEquals(1, z.e);
        assertEquals(Math.scalb(1.0, 600 - RADIX_EXPONENT), z.x);
        assertTrue(isNormalized(z));

        z.set(Math.scalb(1.0, -600), 0);
        assertEquals(-1, z.e);
        assertEquals(Math.scalb(1.0, RADIX_EXPONENT - 600), z.x);
        assertTrue(isNormalized(z));

        z.set(0.75, 0);
        assertEquals(0, z.e);
        assertEquals(0.75, z.x);
    }

    @Test
    void zeroHasZeroExponent() {
        XNumber z = new XNumber();
        z.set(0.0, -7);
        assertEquals(0, z.e);
        assertEquals(0.0, z.toDouble());
    }

    @Test
    void multiplicationKeepsValueAcrossManySteps() {
        // (1/2)^3000 = 2^-3000: далеко за межами double, але точно в X-числах.
        XNumber z = new XNumber();
        z.set(1.0, 0);
        for (int i = 0; i < 3000; i++) {
            z.multiply(0.5);
        }
        assertTrue(isNormalized(z));
        // Відновлюємо log2: log2|x| + 960·e = -3000.
        assertEquals(-3000, Math.getExponent(z.x) + RADIX_EXPONENT * z.e);
        assertEquals(0.0, z.toDouble());
    }

    @Test
    void linearCombinationWithEqualExponents() {
        XNumber p = new XNumber();
        XNumber q = new XNumber();
        XNumber z = new XNumber();
        p.set(3.0, 0);
        q.set(2.0, 0);
        XNumber.linearCombination(2.0, p, -1.0, q, z);
        assertEquals(4.0, z.toDouble());
    }

    @Test
    void linearCombinationWithExponentsDifferingByOne() {
        XNumber p = new XNumber();
        XNumber q = new XNumber();
        XNumber z = new XNumber();
        // p = 2^-500 (e = -1), q = 1·B^-3 = 2^-2880 (e = -3): різниця експонентів 2.
        p.set(Math.scalb(1.0, -500), 0);
        q.set(1.0, -3);
        assertEquals(-1, p.e);
        assertEquals(-3, q.e);
        XNumber.linearCombination(1.0, p, 1.0, q, z);
        // Внесок q у 2^2380 разів менший: результат дорівнює p.
        assertEquals(p.e, z.e);
        assertEquals(p.x, z.x);

        p.set(Math.scalb(1.0, -100), 0);   // e = 0
        q.set(Math.scalb(1.0, -1000), 0);  // e = -1
        XNumber.linearCombination(1.0, p, 1.0, q, z);
        assertEquals(Math.scalb(1.0, -100), z.toDouble());
        XNumber.linearCombination(0.0, p, 1.0, q, z);
        assertEquals(Math.scalb(1.0, -1000), z.toDouble());
    }

    @Test
    void linearCombinationAllowsAliasing() {
        XNumber p = new XNumber();
        XNumber q = new XNumber();
        p.set(1.5, 0);
        q.set(0.5, 0);
        XNumber.linearCombination(1.0, p, 1.0, q, p);
        assertEquals(2.0, p.toDouble());
    }

    @Test
    void conversionToDouble() {
        XNumber z = new XNumber();
        z.set(Math.scalb(1.0, -1000), 0);
        assertEquals(Math.scalb(1.0, -1000), z.toDouble()); // піднормальне, але представне
        z.set(Math.scalb(1.0, -200), 0);
        assertEquals(Math.scalb(1.0, -200), z.toDouble());
        z.set(1.0, -2);
        assertEquals(0.0, z.toDouble());
    }
}
