package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Полігон з кількох кілець: належність точки за правилом парності, інтервали вздовж паралелі, рамка. */
class PolygonTest {

    /** Кільце з пар (довгота, широта). */
    static double[][] ring(double... xy) {
        double[][] r = new double[2][xy.length / 2];
        for (int i = 0; i < xy.length / 2; i++) {
            r[0][i] = xy[2 * i];
            r[1][i] = xy[2 * i + 1];
        }
        return r;
    }

    /** Квадрат 0…10 з отвором 4…6 і окремий квадрат 20…22 (три кільця одного запису). */
    static Polygon squareWithHole() {
        return Polygon.of(List.<double[][]>of(ring(0, 0, 0, 10, 10, 10, 10, 0, 0, 0), ring(4, 4, 6, 4, 6, 6, 4, 6, 4, 4),
                ring(20, 0, 22, 0, 22, 2, 20, 2, 20, 0)));
    }

    @Test
    void evenOddRuleHandlesHolesAndSeparateParts() {
        Polygon p = squareWithHole();
        assertTrue(p.contains(1, 1));
        assertTrue(p.contains(9.5, 5));
        assertFalse(p.contains(5, 5), "отвір");
        assertFalse(p.contains(15, 1), "між частинами");
        assertTrue(p.contains(21, 1), "друга частина");
        assertFalse(p.contains(-1, 5));
        assertFalse(p.contains(5, 11));
    }

    @Test
    void intervalsAlongParallel() {
        Polygon p = squareWithHole();
        assertArrayEquals(new double[] {0, 4, 6, 10}, p.intervals(5), 1e-12);
        assertArrayEquals(new double[] {0, 10, 20, 22}, p.intervals(1), 1e-12);
        assertEquals(0, p.intervals(12).length);
    }

    @Test
    void boundingBox() {
        Polygon p = squareWithHole();
        assertEquals(0, p.west());
        assertEquals(22, p.east());
        assertEquals(0, p.south());
        assertEquals(10, p.north());
    }

    @Test
    void longitudesAbove180AreWrapped() {
        Polygon p = Polygon.of(List.<double[][]>of(ring(-10, -5, 10, -5, 10, 5, -10, 5, -10, -5)));
        assertTrue(p.contains(355, 0), "355° = −5°");
        assertFalse(p.contains(185, 0));
    }

    @Test
    void slantedEdge() {
        // Трикутник (0,0), (10,0), (0,10): гіпотенуза x + y = 10.
        Polygon p = Polygon.of(List.<double[][]>of(ring(0, 0, 10, 0, 0, 10, 0, 0)));
        assertArrayEquals(new double[] {0, 7.5}, p.intervals(2.5), 1e-12);
        assertTrue(p.contains(4.9, 5));
        assertFalse(p.contains(5.1, 5));
    }

    @Test
    void rejectsDegenerateRings() {
        assertThrows(IllegalArgumentException.class, () -> Polygon.of(List.of()));
        assertThrows(IllegalArgumentException.class, () -> Polygon.of(List.<double[][]>of(ring(0, 0, 1, 1))));
    }
}
