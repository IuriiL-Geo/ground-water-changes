package ua.geodesy.gracegw.sh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Тести контейнера коефіцієнтів C̄nm, S̄nm. */
class ShCoefficientsTest {

    @Test
    void storesAndReturnsValues() {
        ShCoefficients x = new ShCoefficients(4);
        assertEquals(4, x.maxDegree());
        x.setC(3, 2, 1.5);
        x.setS(3, 2, -2.5);
        assertEquals(1.5, x.c(3, 2));
        assertEquals(-2.5, x.s(3, 2));
        assertEquals(0.0, x.c(2, 2));
        assertEquals(0.0, x.s(4, 0));
    }

    @Test
    void copyIsIndependent() {
        ShCoefficients x = new ShCoefficients(2);
        x.setC(2, 0, 1.0);
        ShCoefficients y = x.copy();
        y.setC(2, 0, 7.0);
        assertEquals(1.0, x.c(2, 0));
        assertEquals(7.0, y.c(2, 0));
    }

    @Test
    void degreeVarianceSumsSquaresOverOrders() {
        ShCoefficients x = new ShCoefficients(3);
        x.setC(2, 0, 1.0);
        x.setC(2, 1, 2.0);
        x.setS(2, 1, 3.0);
        x.setS(2, 2, 4.0);
        x.setC(3, 3, 10.0);
        assertEquals(1.0 + 4.0 + 9.0 + 16.0, x.degreeVariance(2));
        assertEquals(100.0, x.degreeVariance(3));
        assertEquals(0.0, x.degreeVariance(0));
    }

    @Test
    void rejectsInvalidIndices() {
        ShCoefficients x = new ShCoefficients(3);
        assertThrows(IllegalArgumentException.class, () -> x.c(4, 0));
        assertThrows(IllegalArgumentException.class, () -> x.c(2, 3));
        assertThrows(IllegalArgumentException.class, () -> x.setC(-1, 0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> x.setC(2, -1, 1.0));
        // S̄n0 не має сенсу (sin 0·λ = 0): ненульове значення — помилка.
        assertThrows(IllegalArgumentException.class, () -> x.setS(2, 0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> new ShCoefficients(-1));
    }
}
