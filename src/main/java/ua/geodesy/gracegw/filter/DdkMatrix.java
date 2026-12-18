package ua.geodesy.gracegw.filter;

import static ua.geodesy.gracegw.filter.FilterConstants.BIN_DESCRIPTION_LENGTH;
import static ua.geodesy.gracegw.filter.FilterConstants.BIN_ENDIAN_MARK;
import static ua.geodesy.gracegw.filter.FilterConstants.BIN_LABEL_LENGTH;
import static ua.geodesy.gracegw.filter.FilterConstants.BIN_README_LENGTH;
import static ua.geodesy.gracegw.filter.FilterConstants.BIN_TYPE_LENGTH;
import static ua.geodesy.gracegw.filter.FilterConstants.BIN_VERSION_LENGTH;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import ua.geodesy.gracegw.sh.ShCoefficients;

/**
 * Блочно-діагональна матриця анізотропного фільтра DDK (Kusche, 2007; Kusche et al., 2009) у двійковому
 * форматі R. Rietbroek (BINV2.x, тип {@code BDFULLV0}), як її читає {@code read_BIN.m} репозиторію
 * GRACE-filter (коміт e5ed172e).
 *
 * <p>Будова матриці W: блоки за порядком m і тригонометричною частиною у порядку C0, C1, S1, C2, S2, …,
 * C_L, S_L; блок містить степені n = max(Lmin, m)…Lmax; відфільтровані коефіцієнти
 * x′ = W·x (Kusche et al., 2009, рівн. [перевірити за журнальною версією]). Блоки зберігаються в
 * упакованому вигляді (кожен — квадрат за стовпцями), повна матриця не розгортається.
 *
 * <p>Застосування повторює {@code filterSH.m}: степені n &lt; Lmin не змінюються (одинична матриця),
 * степені n &gt; Lmax обнуляються; якщо вхідний N &lt; Lmax, береться лівий верхній підблок для n ≤ N.
 */
public final class DdkMatrix {

    private static final String SUPPORTED_TYPE = "BDFULLV0";

    private final String description;
    private final int minDegree;
    private final int maxDegree;
    /** Блоки за номером k = 0…(2·Lmax): порядок m = (k+1)/2; k = 0 або непарне — cos, парне &gt; 0 — sin. */
    private final double[][] blocks;
    private final int[] sizes;

    private DdkMatrix(String description, int minDegree, int maxDegree, double[][] blocks, int[] sizes) {
        this.description = description;
        this.minDegree = minDegree;
        this.maxDegree = maxDegree;
        this.blocks = blocks;
        this.sizes = sizes;
    }

    /** Опис матриці із заголовка файлу. */
    public String description() {
        return description;
    }

    /** Найменший степінь Lmin, до якого застосовується фільтр. */
    public int minDegree() {
        return minDegree;
    }

    /** Найбільший степінь Lmax матриці. */
    public int maxDegree() {
        return maxDegree;
    }

    /**
     * Читає файл матриці.
     *
     * @param file файл {@code Wbd_*}
     * @return матриця
     * @throws IOException помилка читання або непідтримуваний формат
     */
    public static DdkMatrix read(Path file) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
        try {
            // Перші два байти («BI») — мітка порядку байтів: 18754 у малому кінці (read_BIN.m).
            if (Short.toUnsignedInt(b.getShort()) != BIN_ENDIAN_MARK) {
                b.order(ByteOrder.BIG_ENDIAN).position(0);
                if (Short.toUnsignedInt(b.getShort()) != BIN_ENDIAN_MARK) {
                    throw new IOException("Не формат BIN (немає мітки порядку байтів): " + file);
                }
            }
            String version = text(b, BIN_VERSION_LENGTH);       // «NV2.1 »
            double ver = Double.parseDouble(version.substring(2).trim());
            String type = text(b, BIN_TYPE_LENGTH);
            if (!type.equals(SUPPORTED_TYPE)) {
                throw new IOException("Непідтримуваний тип матриці " + type + " (потрібен " + SUPPORTED_TYPE + "): "
                        + file);
            }
            String description = text(b, BIN_DESCRIPTION_LENGTH).trim();
            int nints = b.getInt();
            int ndbls = b.getInt();
            int nval1 = b.getInt();
            int nval2 = b.getInt();
            long pval1;
            long pval2;
            if (ver < 2.4) {
                pval1 = Integer.toUnsignedLong(b.getInt());
                pval2 = Integer.toUnsignedLong(b.getInt());
            } else {
                pval1 = b.getLong();
                pval2 = b.getLong();
            }
            int nvec = 0;
            int nread = 0;
            if (ver <= 2.1) {
                pval2 = 1;          // для BDFULLV0 у старих версіях
                nval2 = nval1;
            } else {
                nvec = b.getInt();
                nread = b.getInt();
            }
            int nblocks = b.getInt();
            b.position(b.position() + nread * BIN_README_LENGTH);
            int minDeg = -1;
            int maxDeg = -1;
            String[] intNames = new String[nints];
            for (int i = 0; i < nints; i++) {
                intNames[i] = text(b, BIN_LABEL_LENGTH).trim();
            }
            for (int i = 0; i < nints; i++) {
                long v = ver <= 2.4 ? b.getInt() : b.getLong();
                if (intNames[i].startsWith("Lmax")) {
                    maxDeg = (int) v;
                } else if (intNames[i].startsWith("Lmin")) {
                    minDeg = (int) v;
                }
            }
            b.position(b.position() + ndbls * BIN_LABEL_LENGTH + ndbls * Double.BYTES);
            b.position(b.position() + nval1 * BIN_LABEL_LENGTH);    // опис сторони «TCN/TSN DEGORD»
            int[] blockEnd = new int[nblocks];
            for (int i = 0; i < nblocks; i++) {
                blockEnd[i] = b.getInt();
            }
            if (ver > 2.2) {
                b.position(b.position() + nval2 * BIN_LABEL_LENGTH);
            }
            b.position(b.position() + nvec * nval1 * Double.BYTES);
            if (minDeg < 0 || maxDeg < minDeg || nblocks != 2 * maxDeg + 1) {
                throw new IOException("Некоректні Lmin/Lmax або кількість блоків (" + minDeg + ", " + maxDeg + ", "
                        + nblocks + "): " + file);
            }
            double[][] blocks = new double[nblocks][];
            int[] sizes = new int[nblocks];
            long total = 0;
            for (int k = 0; k < nblocks; k++) {
                sizes[k] = blockEnd[k] - (k == 0 ? 0 : blockEnd[k - 1]);
                int m = (k + 1) / 2;
                if (sizes[k] != maxDeg - Math.max(minDeg, m) + 1) {
                    throw new IOException("Неочікуваний розмір блоку " + k + ": " + sizes[k] + " у " + file);
                }
                blocks[k] = new double[sizes[k] * sizes[k]];
                for (int i = 0; i < blocks[k].length; i++) {
                    blocks[k][i] = b.getDouble();
                }
                total += blocks[k].length;
            }
            if (total != pval1 * pval2 || b.hasRemaining()) {
                throw new IOException("Кількість елементів не збігається із заголовком (" + total + " проти "
                        + pval1 * pval2 + ", залишок " + b.remaining() + " байт): " + file);
            }
            return new DdkMatrix(description, minDeg, maxDeg, blocks, sizes);
        } catch (java.nio.BufferUnderflowException e) {
            throw new IOException("Файл обрізаний: " + file, e);
        }
    }

    private static String text(ByteBuffer b, int length) {
        byte[] bytes = new byte[length];
        b.get(bytes);
        return new String(bytes, StandardCharsets.US_ASCII);
    }

    /**
     * Відфільтровані коефіцієнти x′ = W·x (вхід не змінюється).
     *
     * @param x коефіцієнти (аномалії відносно статичного поля, як вимагає GRACE-filter)
     * @return коефіцієнти того самого степеня
     */
    public ShCoefficients apply(ShCoefficients x) {
        int nmax = x.maxDegree();
        int nout = Math.min(nmax, maxDegree);
        ShCoefficients y = new ShCoefficients(nmax);
        for (int k = 0; k < blocks.length; k++) {
            int m = (k + 1) / 2;
            if (m > nout) {
                break;
            }
            boolean cosine = k == 0 || k % 2 == 1;
            int lo = Math.max(minDegree, m);
            // Степені m ≤ n < Lmin — одинична частина блоку.
            for (int n = m; n < lo && n <= nout; n++) {
                if (cosine) {
                    y.setC(n, m, x.c(n, m));
                } else {
                    y.setS(n, m, x.s(n, m));
                }
            }
            int sz = sizes[k];
            double[] blk = blocks[k];
            for (int n = lo; n <= nout; n++) {
                int i = n - lo;
                double sum = 0;
                for (int j = lo; j <= nout; j++) {
                    double v = cosine ? x.c(j, m) : x.s(j, m);
                    sum += blk[i + (j - lo) * sz] * v;       // упаковано за стовпцями
                }
                if (cosine) {
                    y.setC(n, m, sum);
                } else {
                    y.setS(n, m, sum);
                }
            }
        }
        return y;
    }
}
