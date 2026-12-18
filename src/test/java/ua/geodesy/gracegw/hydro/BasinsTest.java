package ua.geodesy.gracegw.hydro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ua.geodesy.gracegw.hydro.PolygonTest.ring;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Басейни з графа стоку HydroBASINS (NEXT_DOWN): збирання полігонів вище за течією, шлях до гирла. */
class BasinsTest {

    /**
     * 1 → 3, 2 → 3, 3 → 5, 4 → 5, 5 → гирло (0), 6 → гирло; 7 ↔ 8 — цикл (помилка даних).
     * Полігони — одиничні квадрати вздовж екватора: k-й займає довготи k…k+1.
     */
    private static Basins sample() {
        Map<Long, Long> next = new LinkedHashMap<>();
        next.put(1L, 3L);
        next.put(2L, 3L);
        next.put(3L, 5L);
        next.put(4L, 5L);
        next.put(5L, 0L);
        next.put(6L, 0L);
        next.put(7L, 8L);
        next.put(8L, 7L);
        Map<Long, Polygon> poly = new LinkedHashMap<>();
        for (long k : next.keySet()) {
            poly.put(k, Polygon.of(List.<double[][]>of(ring(k, 0, k + 1, 0, k + 1, 1, k, 1, k, 0))));
        }
        return new Basins(next, poly);
    }

    @Test
    void upstreamCollectsTributaries() {
        Basins b = sample();
        assertEquals(Set.of(1L, 2L, 3L), b.upstream(3));
        assertEquals(Set.of(1L, 2L, 3L, 4L, 5L), b.upstream(5));
        assertEquals(Set.of(6L), b.upstream(6));
        assertEquals(Set.of(1L), b.upstream(1));
    }

    @Test
    void downstreamPathEndsAtOutlet() {
        Basins b = sample();
        assertEquals(List.of(1L, 3L, 5L), b.downstream(1));
        assertEquals(5L, b.outlet(2));
        assertEquals(6L, b.outlet(6));
    }

    @Test
    void cyclesAndUnknownIdsAreErrors() {
        Basins b = sample();
        assertThrows(IllegalStateException.class, () -> b.downstream(7));
        assertThrows(IllegalStateException.class, () -> b.upstream(7));
        assertThrows(IllegalArgumentException.class, () -> b.upstream(99));
    }

    @Test
    void polygonAtPoint() {
        Basins b = sample();
        assertEquals(OptionalLong.of(3L), b.polygonAt(3.5, 0.5));
        assertTrue(b.polygonAt(3.5, 5).isEmpty());
        assertEquals(3, b.polygons(b.upstream(3)).size());
    }
}
