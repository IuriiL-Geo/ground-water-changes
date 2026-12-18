package ua.geodesy.gracegw.hydro;

import static ua.geodesy.gracegw.hydro.HydroConstants.HYBAS_ID;
import static ua.geodesy.gracegw.hydro.HydroConstants.HYBAS_NEXT_DOWN;
import static ua.geodesy.gracegw.hydro.HydroConstants.HYBAS_OUTLET;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import ua.geodesy.gracegw.io.ShapefileReader;

/**
 * Річкові басейни з полігонів HydroBASINS (Lehner &amp; Grill, 2013): кожен полігон має ідентифікатор
 * HYBAS_ID і NEXT_DOWN — наступний полігон вниз за течією (0 — гирло). Басейн річки в заданому
 * створі — усі полігони, з яких вода стікає в полігон створу, разом із ним (обхід графа проти течії).
 * Цикли в графі — помилка даних.
 */
public final class Basins {

    private final Map<Long, Long> nextDown;
    private final Map<Long, Polygon> polygons;
    private final Map<Long, List<Long>> upstreamOf;

    /**
     * @param nextDown HYBAS_ID → NEXT_DOWN
     * @param polygons HYBAS_ID → полігон (ті самі ключі)
     */
    public Basins(Map<Long, Long> nextDown, Map<Long, Polygon> polygons) {
        if (!nextDown.keySet().equals(polygons.keySet())) {
            throw new IllegalArgumentException("Ключі графа стоку й полігонів різні");
        }
        this.nextDown = Collections.unmodifiableMap(new LinkedHashMap<>(nextDown));
        this.polygons = Collections.unmodifiableMap(new LinkedHashMap<>(polygons));
        Map<Long, List<Long>> up = new HashMap<>();
        nextDown.forEach((id, next) -> {
            if (next != HYBAS_OUTLET) {
                up.computeIfAbsent(next, k -> new ArrayList<>()).add(id);
            }
        });
        this.upstreamOf = up;
    }

    /** Читає полігони HydroBASINS (.shp і .dbf з атрибутами HYBAS_ID, NEXT_DOWN). */
    public static Basins read(Path shp) throws IOException {
        Map<Long, Long> next = new LinkedHashMap<>();
        Map<Long, Polygon> poly = new LinkedHashMap<>();
        for (ShapefileReader.ShapeRecord r : ShapefileReader.read(shp)) {
            if (r.parts().isEmpty()) {
                continue;
            }
            Object id = r.attributes().get(HYBAS_ID);
            Object nd = r.attributes().get(HYBAS_NEXT_DOWN);
            if (!(id instanceof Long) || !(nd instanceof Long)) {
                throw new IOException("Запис " + r.number() + ": немає цілих " + HYBAS_ID + " і " + HYBAS_NEXT_DOWN);
            }
            next.put((Long) id, (Long) nd);
            poly.put((Long) id, Polygon.of(r.parts()));
        }
        return new Basins(next, poly);
    }

    private void require(long id) {
        if (!nextDown.containsKey(id)) {
            throw new IllegalArgumentException("Невідомий HYBAS_ID " + id);
        }
    }

    /** Усі полігони вище за течією від {@code id}, разом із ним. */
    public Set<Long> upstream(long id) {
        require(id);
        Set<Long> seen = new LinkedHashSet<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();
        queue.add(id);
        seen.add(id);
        while (!queue.isEmpty()) {
            for (long u : upstreamOf.getOrDefault(queue.poll(), List.of())) {
                if (!seen.add(u)) {
                    throw new IllegalStateException("Цикл у графі стоку біля HYBAS_ID " + u);
                }
                queue.add(u);
            }
        }
        if (inCycle(id)) {
            throw new IllegalStateException("Полігон " + id + " лежить на циклі графа стоку");
        }
        return Collections.unmodifiableSet(seen);
    }

    private boolean inCycle(long id) {
        try {
            downstream(id);
            return false;
        } catch (IllegalStateException e) {
            return true;
        }
    }

    /** Шлях від {@code id} вниз за течією до гирла включно. */
    public List<Long> downstream(long id) {
        require(id);
        List<Long> path = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        long cur = id;
        while (true) {
            if (!seen.add(cur)) {
                throw new IllegalStateException("Цикл у графі стоку: " + seen);
            }
            path.add(cur);
            long next = nextDown.get(cur);
            if (next == HYBAS_OUTLET || !nextDown.containsKey(next)) {
                return Collections.unmodifiableList(path);
            }
            cur = next;
        }
    }

    /** Гирловий полігон для {@code id} (останній на шляху вниз за течією). */
    public long outlet(long id) {
        List<Long> p = downstream(id);
        return p.get(p.size() - 1);
    }

    /** Полігон, що містить точку (перший знайдений), або порожньо. */
    public OptionalLong polygonAt(double lon, double lat) {
        for (Map.Entry<Long, Polygon> e : polygons.entrySet()) {
            if (e.getValue().contains(lon, lat)) {
                return OptionalLong.of(e.getKey());
            }
        }
        return OptionalLong.empty();
    }

    /** Полігони за ідентифікаторами. */
    public List<Polygon> polygons(Set<Long> ids) {
        List<Polygon> out = new ArrayList<>(ids.size());
        for (long id : ids) {
            require(id);
            out.add(polygons.get(id));
        }
        return out;
    }
}
