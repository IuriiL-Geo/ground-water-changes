package ua.geodesy.gracegw.corr;

/**
 * Опорний період аномалій у десяткових роках, межі включно. Значення — параметр конфігурації
 * (CLAUDE.md: типово 2004.0–2009.999, як у масконах JPL і CSR), а не константа коду.
 */
public record ReferencePeriod(double startYear, double endYear) {

    public ReferencePeriod {
        if (!(endYear > startYear)) {
            throw new IllegalArgumentException("Кінець опорного періоду має бути пізніше початку: "
                    + startYear + " … " + endYear);
        }
    }

    /** Чи належить момент (середина інтервалу, десятковий рік) періоду. */
    public boolean contains(double year) {
        return year >= startYear && year <= endYear;
    }
}
