package ua.geodesy.gracegw.io;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Читач рядів рівня водної поверхні DAHITI (Database for Hydrological Time Series of Inland Waters,
 * DGFI-TUM; Schwatke et al., 2015, Hydrol. Earth Syst. Sci. 19, 4345–4364) у форматі JSON API v2
 * (download-water-level): заголовок (dahiti_id, target_name, longitude, latitude) і масив
 * {@code data} записів {@code datetime} («рррр-ММ-дд гг:хх:сс», UTC), {@code wse} (висота поверхні
 * над геоїдом, м) і {@code wse_u} (її невизначеність, м). Файли зберігає сценарій
 * {@code scripts/download/dahiti.sh}.
 */
public final class DahitiReader {

    /** Один вимір: момент (UTC), висота поверхні води, м, і її невизначеність, м. */
    public record Level(LocalDateTime time, double height, double sigma) {
    }

    /** Ряд рівня однієї цілі DAHITI; виміри впорядковано за часом. */
    public record WaterLevels(long id, String name, double longitude, double latitude, List<Level> levels) {
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private DahitiReader() {
    }

    /**
     * Читає ряд рівня. Записи без висоти (null) пропускаються.
     *
     * @throws IOException якщо файл не JSON, немає масиву data (наприклад, відповідь API про помилку)
     *                     або дата має інший формат
     */
    public static WaterLevels readWaterLevel(Path file) throws IOException {
        Object root = Json.parse(Files.readString(file, StandardCharsets.UTF_8));
        if (!(root instanceof Map<?, ?> m) || !(m.get("data") instanceof List<?> data)) {
            throw new IOException("Немає масиву data (відповідь API про помилку?): " + file);
        }
        List<Level> levels = new ArrayList<>(data.size());
        for (Object o : data) {
            if (!(o instanceof Map<?, ?> r) || !(r.get("wse") instanceof Double h)) {
                continue;
            }
            LocalDateTime t;
            try {
                t = LocalDateTime.parse(String.valueOf(r.get("datetime")), TIME);
            } catch (DateTimeParseException e) {
                throw new IOException("Неправильна дата «" + r.get("datetime") + "»: " + file, e);
            }
            double sigma = r.get("wse_u") instanceof Double u ? u : Double.NaN;
            levels.add(new Level(t, h, sigma));
        }
        levels.sort(Comparator.comparing(Level::time));
        return new WaterLevels(number(m, "dahiti_id", file).longValue(), String.valueOf(m.get("target_name")),
                number(m, "longitude", file), number(m, "latitude", file), List.copyOf(levels));
    }

    private static Double number(Map<?, ?> m, String key, Path file) throws IOException {
        if (m.get(key) instanceof Double d) {
            return d;
        }
        throw new IOException("Немає числового поля " + key + ": " + file);
    }
}
