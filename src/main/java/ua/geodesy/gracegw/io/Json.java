package ua.geodesy.gracegw.io;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Мінімальний розбирач JSON (RFC 8259) для невеликих файлів-відповідей API (DAHITI): об'єкт —
 * {@link Map} (порядок ключів збережено), масив — {@link List}, число — {@link Double}, рядок —
 * {@link String}, true/false — {@link Boolean}, null — {@code null}. Окрема бібліотека не потрібна,
 * бо формат простий, а файли малі.
 */
final class Json {

    private final String s;
    private int pos;

    private Json(String s) {
        this.s = s;
    }

    /** Розбирає весь текст; зайві символи після значення — помилка. */
    static Object parse(String text) throws IOException {
        Json p = new Json(text);
        p.skipSpace();
        Object v = p.value();
        p.skipSpace();
        if (p.pos != p.s.length()) {
            throw p.error("зайві символи після значення");
        }
        return v;
    }

    private IOException error(String what) {
        return new IOException("JSON, позиція " + pos + ": " + what);
    }

    private void skipSpace() {
        while (pos < s.length() && " \t\r\n".indexOf(s.charAt(pos)) >= 0) {
            pos++;
        }
    }

    private char peek() throws IOException {
        if (pos >= s.length()) {
            throw error("несподіваний кінець тексту");
        }
        return s.charAt(pos);
    }

    private void expect(char c) throws IOException {
        if (peek() != c) {
            throw error("очікувався символ «" + c + "»");
        }
        pos++;
    }

    private Object value() throws IOException {
        char c = peek();
        return switch (c) {
            case '{' -> object();
            case '[' -> array();
            case '"' -> string();
            case 't' -> literal("true", Boolean.TRUE);
            case 'f' -> literal("false", Boolean.FALSE);
            case 'n' -> literal("null", null);
            default -> number();
        };
    }

    private Object literal(String word, Object v) throws IOException {
        if (!s.startsWith(word, pos)) {
            throw error("невідоме значення");
        }
        pos += word.length();
        return v;
    }

    private Map<String, Object> object() throws IOException {
        expect('{');
        Map<String, Object> m = new LinkedHashMap<>();
        skipSpace();
        if (peek() == '}') {
            pos++;
            return Collections.unmodifiableMap(m);
        }
        while (true) {
            skipSpace();
            String key = string();
            skipSpace();
            expect(':');
            skipSpace();
            m.put(key, value());
            skipSpace();
            if (peek() == ',') {
                pos++;
            } else {
                expect('}');
                return Collections.unmodifiableMap(m);
            }
        }
    }

    private List<Object> array() throws IOException {
        expect('[');
        List<Object> a = new ArrayList<>();
        skipSpace();
        if (peek() == ']') {
            pos++;
            return Collections.unmodifiableList(a);
        }
        while (true) {
            skipSpace();
            a.add(value());
            skipSpace();
            if (peek() == ',') {
                pos++;
            } else {
                expect(']');
                return Collections.unmodifiableList(a);
            }
        }
    }

    private String string() throws IOException {
        expect('"');
        StringBuilder b = new StringBuilder();
        while (true) {
            char c = peek();
            pos++;
            if (c == '"') {
                return b.toString();
            }
            if (c != '\\') {
                b.append(c);
                continue;
            }
            char e = peek();
            pos++;
            switch (e) {
                case '"', '\\', '/' -> b.append(e);
                case 'b' -> b.append('\b');
                case 'f' -> b.append('\f');
                case 'n' -> b.append('\n');
                case 'r' -> b.append('\r');
                case 't' -> b.append('\t');
                case 'u' -> {
                    if (pos + 4 > s.length()) {
                        throw error("обірвана послідовність \\u");
                    }
                    try {
                        b.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                    } catch (NumberFormatException ex) {
                        throw error("неправильна послідовність \\u");
                    }
                    pos += 4;
                }
                default -> throw error("невідома екранована послідовність");
            }
        }
    }

    private Double number() throws IOException {
        int start = pos;
        while (pos < s.length() && "+-0123456789.eE".indexOf(s.charAt(pos)) >= 0) {
            pos++;
        }
        if (start == pos) {
            throw error("очікувалося значення");
        }
        try {
            return Double.valueOf(s.substring(start, pos));
        } catch (NumberFormatException e) {
            throw error("не число «" + s.substring(start, pos) + "»");
        }
    }
}
