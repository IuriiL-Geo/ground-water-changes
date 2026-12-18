package ua.geodesy.gracegw.io;

import static ua.geodesy.gracegw.io.IoConstants.DBF_FIELD_DECIMALS_OFFSET;
import static ua.geodesy.gracegw.io.IoConstants.DBF_FIELD_DESCRIPTOR_LENGTH;
import static ua.geodesy.gracegw.io.IoConstants.DBF_FIELD_LENGTH_OFFSET;
import static ua.geodesy.gracegw.io.IoConstants.DBF_FIELD_NAME_LENGTH;
import static ua.geodesy.gracegw.io.IoConstants.DBF_FIELD_TYPE_OFFSET;
import static ua.geodesy.gracegw.io.IoConstants.DBF_HEADER_LENGTH_OFFSET;
import static ua.geodesy.gracegw.io.IoConstants.DBF_HEADER_TERMINATOR;
import static ua.geodesy.gracegw.io.IoConstants.DBF_RECORD_COUNT_OFFSET;
import static ua.geodesy.gracegw.io.IoConstants.DBF_RECORD_LENGTH_OFFSET;
import static ua.geodesy.gracegw.io.IoConstants.SHP_BOX_BYTES;
import static ua.geodesy.gracegw.io.IoConstants.SHP_FILE_CODE;
import static ua.geodesy.gracegw.io.IoConstants.SHP_FILE_LENGTH_OFFSET;
import static ua.geodesy.gracegw.io.IoConstants.SHP_HEADER_LENGTH;
import static ua.geodesy.gracegw.io.IoConstants.SHP_NULL;
import static ua.geodesy.gracegw.io.IoConstants.SHP_POLYGON_TYPES;
import static ua.geodesy.gracegw.io.IoConstants.SHP_WORD_BYTES;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Читач полігонів ESRI Shapefile (.shp) разом з атрибутами з однойменного файлу dBASE (.dbf) —
 * межі країн (Natural Earth) і басейнів (HydroBASINS). Формат — ESRI Shapefile Technical Description
 * (ESRI, 1998): заголовок 100 байтів, далі записи «номер, довжина (великий порядок байтів) + вміст
 * (малий порядок байтів)». Підтримуються полігони (типи 5, 15, 25; координати Z і M пропускаються)
 * і нульові записи.
 *
 * <p>Атрибути: поля C — рядок без кінцевих пробілів; N і F — {@link Long} для цілих (без знаків після
 * коми) і {@link Double} для решти; порожнє числове поле — {@code null}. Кінцеві пробіли й нульові
 * байти доповнення відкидаються. Кодування рядків — з файлу
 * .cpg, якщо він є, інакше UTF-8.
 */
public final class ShapefileReader {

    /**
     * Один запис: номер (з 1), частини полігона ({@code part[0]} — x (довгота), {@code part[1]} — y
     * (широта), градуси; кільця замкнені, як у файлі) і атрибути в порядку полів .dbf.
     */
    public record ShapeRecord(int number, List<double[][]> parts, Map<String, Object> attributes) {
    }

    private ShapefileReader() {
    }

    /**
     * Читає всі записи .shp і відповідні записи .dbf (той самий шлях з розширенням .dbf).
     *
     * @throws IOException якщо файлу немає, формат не той або кількості записів .shp і .dbf різні
     */
    public static List<ShapeRecord> read(Path shp) throws IOException {
        return read(shp, null);
    }

    /**
     * Читає лише полігони, рамка яких (з заголовка запису) перетинає задану, — для великих наборів
     * (HydroLAKES, 1,4 млн полігонів): точки й атрибути інших записів не розбираються. Нульові записи
     * пропускаються. Номери записів — як у файлі.
     *
     * @param xmin мінімальна довгота рамки, градуси (так само {@code ymin}, {@code xmax}, {@code ymax})
     * @throws IOException якщо файлу немає, формат не той або кількості записів .shp і .dbf різні
     */
    public static List<ShapeRecord> read(Path shp, double xmin, double ymin, double xmax, double ymax)
            throws IOException {
        return read(shp, new double[] {xmin, ymin, xmax, ymax});
    }

    private static List<ShapeRecord> read(Path shp, double[] box) throws IOException {
        Shapes shapes = readShp(shp, box);
        Path dbf = sibling(shp, ".dbf");
        if (!Files.exists(dbf)) {
            throw new IOException("Немає файлу атрибутів " + dbf);
        }
        List<Map<String, Object>> attrs = readDbf(dbf, charset(shp), shapes.total(), shapes.numbers());
        List<ShapeRecord> out = new ArrayList<>(shapes.parts().size());
        for (int k = 0; k < shapes.parts().size(); k++) {
            out.add(new ShapeRecord(shapes.numbers()[k], shapes.parts().get(k), attrs.get(k)));
        }
        return Collections.unmodifiableList(out);
    }

    /** Відібрані записи .shp: номери (з 1), частини і загальна кількість записів у файлі. */
    private record Shapes(int[] numbers, List<List<double[][]>> parts, int total) {
    }

    /** Відображення файлу в пам'ять (лише читання): великі файли не копіюються в купу. */
    private static ByteBuffer map(Path file) throws IOException {
        try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
            if (ch.size() > Integer.MAX_VALUE) {
                throw new IOException("Файл більший за 2 ГБ: " + file);
            }
            return ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size());
        }
    }

    private static Path sibling(Path shp, String ext) {
        String name = shp.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return shp.resolveSibling((dot < 0 ? name : name.substring(0, dot)) + ext);
    }

    private static Charset charset(Path shp) throws IOException {
        Path cpg = sibling(shp, ".cpg");
        if (Files.exists(cpg)) {
            String name = Files.readString(cpg, StandardCharsets.US_ASCII).trim();
            if (Charset.isSupported(name)) {
                return Charset.forName(name);
            }
        }
        return StandardCharsets.UTF_8;
    }

    private static Shapes readShp(Path shp, double[] box) throws IOException {
        ByteBuffer b = map(shp);
        if (b.limit() < SHP_HEADER_LENGTH || b.order(ByteOrder.BIG_ENDIAN).getInt(0) != SHP_FILE_CODE) {
            throw new IOException("Не файл ESRI Shapefile: " + shp);
        }
        long declared = (long) b.getInt(SHP_FILE_LENGTH_OFFSET) * SHP_WORD_BYTES;
        if (declared != b.limit()) {
            throw new IOException("Довжина у заголовку " + declared + " ≠ розміру файлу " + b.limit() + ": " + shp);
        }
        List<List<double[][]>> parts = new ArrayList<>();
        List<Integer> numbers = new ArrayList<>();
        int total = 0;
        int pos = SHP_HEADER_LENGTH;
        while (pos < b.limit()) {
            b.order(ByteOrder.BIG_ENDIAN);
            int contentBytes = b.getInt(pos + Integer.BYTES) * SHP_WORD_BYTES;
            int start = pos + 2 * Integer.BYTES;
            total++;
            if (start + contentBytes > b.limit()) {
                throw new IOException("Запис " + total + " виходить за кінець файлу: " + shp);
            }
            b.order(ByteOrder.LITTLE_ENDIAN);
            int type = b.getInt(start);
            if (type == SHP_NULL) {
                if (box == null) {
                    parts.add(List.of());
                    numbers.add(total);
                }
            } else if (SHP_POLYGON_TYPES.contains(type)) {
                if (box == null || intersects(b, start + Integer.BYTES, box)) {
                    parts.add(polygon(b, start + Integer.BYTES, shp, total));
                    numbers.add(total);
                }
            } else {
                throw new IOException("Тип фігури " + type + " не підтримується (лише полігони): " + shp);
            }
            pos = start + contentBytes;
        }
        return new Shapes(numbers.stream().mapToInt(Integer::intValue).toArray(), parts, total);
    }

    /** Чи перетинає рамка запису (xmin, ymin, xmax, ymax на початку вмісту полігона) задану рамку. */
    private static boolean intersects(ByteBuffer b, int pos, double[] box) {
        double xmin = b.getDouble(pos);
        double ymin = b.getDouble(pos + Double.BYTES);
        double xmax = b.getDouble(pos + 2 * Double.BYTES);
        double ymax = b.getDouble(pos + 3 * Double.BYTES);
        return xmax >= box[0] && xmin <= box[2] && ymax >= box[1] && ymin <= box[3];
    }

    /** Вміст полігона після типу: рамка, кількість частин і точок, індекси початку частин, точки (x, y). */
    private static List<double[][]> polygon(ByteBuffer b, int pos, Path shp, int number) throws IOException {
        int p = pos + SHP_BOX_BYTES;
        int nParts = b.getInt(p);
        int nPoints = b.getInt(p + Integer.BYTES);
        p += 2 * Integer.BYTES;
        if (nParts <= 0 || nPoints < nParts) {
            throw new IOException("Запис " + number + ": частин " + nParts + ", точок " + nPoints + ": " + shp);
        }
        int[] first = new int[nParts + 1];
        for (int k = 0; k < nParts; k++) {
            first[k] = b.getInt(p);
            p += Integer.BYTES;
        }
        first[nParts] = nPoints;
        List<double[][]> parts = new ArrayList<>(nParts);
        for (int k = 0; k < nParts; k++) {
            int n = first[k + 1] - first[k];
            if (n <= 0) {
                throw new IOException("Запис " + number + ": порожня частина " + k + ": " + shp);
            }
            double[][] xy = new double[2][n];
            for (int i = 0; i < n; i++) {
                int q = p + 2 * Double.BYTES * (first[k] + i);
                xy[0][i] = b.getDouble(q);
                xy[1][i] = b.getDouble(q + Double.BYTES);
            }
            parts.add(xy);
        }
        return Collections.unmodifiableList(parts);
    }

    private record Field(String name, char type, int length, int decimals) {
    }

    /** Атрибути записів із заданими номерами (з 1); {@code total} — кількість записів у .shp. */
    private static List<Map<String, Object>> readDbf(Path dbf, Charset cs, int total, int[] numbers)
            throws IOException {
        ByteBuffer b = map(dbf).order(ByteOrder.LITTLE_ENDIAN);
        int count = b.getInt(DBF_RECORD_COUNT_OFFSET);
        int headLen = Short.toUnsignedInt(b.getShort(DBF_HEADER_LENGTH_OFFSET));
        int recLen = Short.toUnsignedInt(b.getShort(DBF_RECORD_LENGTH_OFFSET));
        List<Field> fields = new ArrayList<>();
        for (int p = DBF_FIELD_DESCRIPTOR_LENGTH; p < headLen && b.get(p) != DBF_HEADER_TERMINATOR;
                p += DBF_FIELD_DESCRIPTOR_LENGTH) {
            int nameLen = 0;
            while (nameLen < DBF_FIELD_NAME_LENGTH && b.get(p + nameLen) != 0) {
                nameLen++;
            }
            fields.add(new Field(new String(bytes(b, p, nameLen), StandardCharsets.US_ASCII).trim(),
                    (char) b.get(p + DBF_FIELD_TYPE_OFFSET), Byte.toUnsignedInt(b.get(p + DBF_FIELD_LENGTH_OFFSET)),
                    Byte.toUnsignedInt(b.get(p + DBF_FIELD_DECIMALS_OFFSET))));
        }
        if (1 + fields.stream().mapToInt(Field::length).sum() != recLen) {
            throw new IOException("Довжина запису .dbf не дорівнює сумі довжин полів: " + dbf);
        }
        if ((long) headLen + (long) count * recLen > b.limit()) {
            throw new IOException("Файл .dbf коротший, ніж оголошено в заголовку: " + dbf);
        }
        if (count != total) {
            throw new IOException("Записів у .shp " + total + ", а в .dbf " + count + ": " + dbf);
        }
        List<Map<String, Object>> out = new ArrayList<>(numbers.length);
        for (int number : numbers) {
            int p = headLen + (number - 1) * recLen + 1;   // перший байт запису — позначка вилучення
            Map<String, Object> row = new LinkedHashMap<>();
            for (Field f : fields) {
                String raw = new String(bytes(b, p, f.length()), cs);
                row.put(f.name(), value(f, raw, dbf, number));
                p += f.length();
            }
            out.add(Collections.unmodifiableMap(row));
        }
        return out;
    }

    private static byte[] bytes(ByteBuffer b, int pos, int len) {
        byte[] out = new byte[len];
        b.get(pos, out);
        return out;
    }

    private static Object value(Field f, String raw, Path dbf, int record) throws IOException {
        // Поля доповнюються пробілами, а в деяких файлах (Natural Earth) — нульовими байтами.
        String s = raw.replace('\u0000', ' ').strip();
        if (f.type() != 'N' && f.type() != 'F') {
            return s;
        }
        if (s.isEmpty()) {
            return null;
        }
        try {
            return f.decimals() == 0 && f.type() == 'N' ? (Object) Long.parseLong(s) : (Object) Double.parseDouble(s);
        } catch (NumberFormatException e) {
            throw new IOException("Запис " + record + ", поле " + f.name() + ": не число «" + s + "»: " + dbf, e);
        }
    }
}
