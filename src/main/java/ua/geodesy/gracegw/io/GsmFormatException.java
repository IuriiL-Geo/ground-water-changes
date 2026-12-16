package ua.geodesy.gracegw.io;

import java.io.IOException;

/** Порушення формату вхідного файлу (GSM, TN-13, TN-14) з назвою файлу і номером рядка. */
public class GsmFormatException extends IOException {

    private static final long serialVersionUID = 1L;

    public GsmFormatException(String file, int line, String message) {
        super(file + (line > 0 ? ", рядок " + line : "") + ": " + message);
    }

    public GsmFormatException(String file, int line, String message, Throwable cause) {
        super(file + (line > 0 ? ", рядок " + line : "") + ": " + message, cause);
    }
}
