package ua.geodesy.gracegw.io;

import static ua.geodesy.gracegw.io.IoConstants.RAW_DATA_DIR;
import static ua.geodesy.gracegw.io.IoConstants.RAW_DATA_PARENT;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Перевірки шляхів для запису результатів. */
final class OutputPaths {

    private OutputPaths() {
    }

    /**
     * Готує шлях до запису: забороняє писати в {@code data/raw/} (сирі дані лише для читання)
     * і створює батьківські каталоги.
     *
     * @return абсолютний нормалізований шлях
     */
    static Path prepare(Path path) throws IOException {
        Path p = path.toAbsolutePath().normalize();
        for (int i = 0; i + 1 < p.getNameCount(); i++) {
            if (p.getName(i).toString().equals(RAW_DATA_PARENT)
                    && p.getName(i + 1).toString().equals(RAW_DATA_DIR)) {
                throw new IllegalArgumentException("Запис у data/raw заборонено (лише читання): " + p);
            }
        }
        Path parent = p.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        return p;
    }
}
