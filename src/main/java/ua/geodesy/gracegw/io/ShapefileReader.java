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
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
        List<List<double[][]>> shapes = readShp(shp);
        Path dbf = sibling(shp, ".dbf");
        if (!Files.exists(dbf)) {
            throw new IOException("Немає файлу атрибутів " + dbf);
        }
        List<Map<String, Object>> attrs = readDbf(dbf, charset(shp));
        if (attrs.size() != shapes.size()) {
            throw new IOException("Записів у .shp " + shapes.size() + ", а в .dbf " + attrs.size() + ": " + shp);
        }
        List<ShapeRecord> out = new ArrayList<>(shapes.size());
        for (int k = 0; k < shapes.size(); k++) {
            out.add(new ShapeRecord(k + 1, shapes.get(k), attrs.get(k)));
        }
        return Collections.unmodifiableList(out);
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

    private static List<List<double[][]>> readShp(Path shp) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(shp));
        if (b.limit() < SHP_HEADER_LENGTH || b.order(ByteOrder.BIG_ENDIAN).getInt(0) != SHP_FILE_CODE) {
            throw new IOException("Не файл ESRI Shapefile: " + shp);
        }
        long declared = (long) b.getInt(SHP_FILE_LENGTH_OFFSET) * SHP_WORD_BYTES;
        if (declared != b.limit()) {
            throw new IOException("Довжина у заголовку " + declared + " ≠ розміру файлу " + b.limit() + ": " + shp);
        }
        List<List<double[][]>> out = new ArrayList<>();
        int pos = SHP_HEADER_LENGTH;
        while (pos < b.limit()) {
            b.order(ByteOrder.BIG_ENDIAN);
            int contentBytes = b.getInt(pos + Integer.BYTES) * SHP_WORD_BYTES;
            int start = pos + 2 * Integer.BYTES;
            if (start + contentBytes > b.limit()) {
                throw new IOException("Запис " + (out.size() + 1) + " виходить за кінець файлу: " + shp);
            }
            b.order(ByteOrder.LITTLE_ENDIAN);
            int type = b.getInt(start);
            if (type == SHP_NULL) {
                out.add(List.of());
            } else if (SHP_POLYGON_TYPES.contains(type)) {
                out.add(polygon(b, start + Integer.BYTES, shp, out.size() + 1));
            } else {
                throw new IOException("Тип фігури " + type + " не підтримується (лише полігони): " + shp);
            }
            pos = start + contentBytes;
        }
        return out;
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

    private static List<Map<String, Object>> readDbf(Path dbf, Charset cs) throws IOException {
        byte[] bytes = Files.readAllBytes(dbf);
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int count = b.getInt(DBF_RECORD_COUNT_OFFSET);
        int headLen = Short.toUnsignedInt(b.getShort(DBF_HEADER_LENGTH_OFFSET));
        int recLen = Short.toUnsignedInt(b.getShort(DBF_RECORD_LENGTH_OFFSET));
        List<Field> fields = new ArrayList<>();
        for (int p = DBF_FIELD_DESCRIPTOR_LENGTH; p < headLen && bytes[p] != DBF_HEADER_TERMINATOR;
                p += DBF_FIELD_DESCRIPTOR_LENGTH) {
            int nameLen = 0;
            while (nameLen < DBF_FIELD_NAME_LENGTH && bytes[p + nameLen] != 0) {
                nameLen++;
            }
            fields.add(new Field(new String(bytes, p, nameLen, StandardCharsets.US_ASCII).trim(),
                    (char) bytes[p + DBF_FIELD_TYPE_OFFSET], Byte.toUnsignedInt(bytes[p + DBF_FIELD_LENGTH_OFFSET]),
                    Byte.toUnsignedInt(bytes[p + DBF_FIELD_DECIMALS_OFFSET])));
        }
        if (1 + fields.stream().mapToInt(Field::length).sum() != recLen) {
            throw new IOException("Довжина запису .dbf не дорівнює сумі довжин полів: " + dbf);
        }
        if ((long) headLen + (long) count * recLen > bytes.length) {
            throw new IOException("Файл .dbf коротший, ніж оголошено в заголовку: " + dbf);
        }
        List<Map<String, Object>> out = new ArrayList<>(count);
        for (int r = 0; r < count; r++) {
            int p = headLen + r * recLen + 1;   // перший байт запису — позначка вилучення
            Map<String, Object> row = new LinkedHashMap<>();
            for (Field f : fields) {
                String raw = new String(bytes, p, f.length(), cs);
                row.put(f.name(), value(f, raw, dbf, r + 1));
                p += f.length();
            }
            out.add(Collections.unmodifiableMap(row));
        }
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
