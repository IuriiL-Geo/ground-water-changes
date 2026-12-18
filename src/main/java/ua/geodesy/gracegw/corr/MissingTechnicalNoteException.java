package ua.geodesy.gracegw.corr;

/** Для місяця GSM немає потрібного запису TN-13 або TN-14 (наприклад, TN-13 ще не оновлено). */
public class MissingTechnicalNoteException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public MissingTechnicalNoteException(String message) {
        super(message);
    }
}
