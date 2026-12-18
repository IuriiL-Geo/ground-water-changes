package ua.geodesy.gracegw.io;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Проєкції для координат свердловин EUGM (EPSG:3035) і полігонів GLHYMPS 2.0 (Cylindrical Equal Area):
 * контрольні приклади з першоджерел і обернення.
 */
class ProjectionsTest {

    private static final double RAD = Math.PI / 180.0;

    /** IOGP (2019), GN 7-2, розд. 3.3.2, приклад ETRS89 / ETRS-LAEA, с. 79: φ = 50° пн. ш., λ = 5° сх. д. */
    @Test
    void etrsLaeaForwardMatchesIogpExample() {
        double[] en = Projections.etrsLaeaForward(50.0 * RAD, 5.0 * RAD);
        assertEquals(3_962_799.45, en[0], 0.01);
        assertEquals(2_999_718.85, en[1], 0.01);
    }

    /** Той самий приклад, обернене перетворення (GN 7-2, с. 79): назад до 50° пн. ш., 5° сх. д. */
    @Test
    void etrsLaeaInverseMatchesIogpExample() {
        double[] latLon = Projections.etrsLaeaInverse(3_962_799.45, 2_999_718.85);
        // 1e-9 рад ≈ 6 мм на поверхні Землі
        assertEquals(50.0 * RAD, latLon[0], 1e-9);
        assertEquals(5.0 * RAD, latLon[1], 1e-9);
    }

    /** Обернене ∘ пряме = тотожність для точок регіону дослідження (Київ, Карпати, Чорнобиль, Крим). */
    @Test
    void etrsLaeaRoundTrip() {
        double[][] points = {{50.45, 30.52}, {48.3, 23.0}, {51.39, 30.15}, {44.6, 33.5}, {52.0, 10.0}};
        for (double[] p : points) {
            double[] en = Projections.etrsLaeaForward(p[0] * RAD, p[1] * RAD);
            double[] back = Projections.etrsLaeaInverse(en[0], en[1]);
            assertEquals(p[0] * RAD, back[0], 1e-9, "широта " + p[0]);
            assertEquals(p[1] * RAD, back[1], 1e-12, "довгота " + p[1]);
        }
    }

    /**
     * Snyder (1987), USGS PP 1395, с. 281 (числовий приклад до рівн. 10-13…10-15): еліпсоїд Кларка 1866,
     * стандартна паралель 5°, центральний меридіан 75° зх. д., точка 5° пн. ш., 78° зх. д. (широту точки
     * підтверджує обернений приклад на с. 284–285)
     */
    @Test
    void cylindricalEqualAreaMatchesSnyderExample() {
        Projections.Ellipsoid clarke1866 = Projections.Ellipsoid.ofSquaredEccentricity(6_378_206.4, 0.00676866);
        double[] xy = Projections.ceaForward(clarke1866, 5.0 * RAD, -75.0 * RAD, 5.0 * RAD, -78.0 * RAD);
        assertEquals(-332_699.8, xy[0], 0.1);
        assertEquals(554_248.5, xy[1], 0.1);
    }

    /**
     * Рівновеликість: смуга від екватора до полюса на всій довжині екватора має площу половини поверхні
     * еліпсоїда, 2π·a²·q_p/2 = 2π·R_A² (R_A — радіус автального кола, GN 7-2, Implementation notes).
     */
    @Test
    void cylindricalEqualAreaPreservesHemisphereArea() {
        Projections.Ellipsoid wgs84 = Projections.WGS84;
        double[] pole = Projections.ceaForward(wgs84, 0.0, 0.0, Math.PI / 2, Math.PI);
        double[] west = Projections.ceaForward(wgs84, 0.0, 0.0, 0.0, -Math.PI);
        double width = pole[0] - west[0];
        double area = width * pole[1];
        double authalic = wgs84.authalicRadius();
        assertEquals(2 * Math.PI * authalic * authalic, area, 1e-6 * area);
    }

    /** Для еліпсоїда без сплюснутості (сфера) CEA зводиться до сферичних формул GN 7-2, розд. 3.2.6.1. */
    @Test
    void cylindricalEqualAreaOnNearSphereMatchesSphericalFormula() {
        double r = 6_371_000.0;
        Projections.Ellipsoid sphere = Projections.Ellipsoid.ofSquaredEccentricity(r, 1e-12);
        double lat = 47.3 * RAD;
        double lon = 34.2 * RAD;
        double[] xy = Projections.ceaForward(sphere, 0.0, 0.0, lat, lon);
        assertEquals(r * lon, xy[0], 1e-3);
        assertEquals(r * Math.sin(lat), xy[1], 1e-3);
    }
}
