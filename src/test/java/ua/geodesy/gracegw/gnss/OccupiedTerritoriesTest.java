package ua.geodesy.gracegw.gnss;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Межа використання даних станцій на тимчасово окупованих Російською Федерацією територіях України. */
class OccupiedTerritoriesTest {

    @Test
    void crimeaAndSevastopolSince2014UnlessInternationalSource() {
        assertTrue(OccupiedTerritories.dataUntil("CRAO", "UA-43").isEmpty());
        assertTrue(OccupiedTerritories.dataUntil("KTVL", "UA-43").isEmpty());
        assertEquals(Optional.of(GnssConstants.OCCUPATION_2014), OccupiedTerritories.dataUntil("НОВА", "UA-43"));
        assertEquals(Optional.of(GnssConstants.OCCUPATION_2014), OccupiedTerritories.dataUntil("SEVA", "UA-40"));
    }

    @Test
    void reviewedStationsInPartlyOccupiedOblasts() {
        assertTrue(OccupiedTerritories.dataUntil("ALCI", "UA-09").isEmpty());
        assertEquals(Optional.of(GnssConstants.OCCUPATION_2022), OccupiedTerritories.dataUntil("MARP", "UA-14"));
        assertTrue(OccupiedTerritories.dataUntil("KHAR", "UA-63").isEmpty());
        assertTrue(OccupiedTerritories.dataUntil("ZPRS", "UA-23").isEmpty());
    }

    @Test
    void unrestrictedElsewhere() {
        assertTrue(OccupiedTerritories.dataUntil("SULP", "UA-46").isEmpty());
        assertTrue(OccupiedTerritories.dataUntil("BOR1", "PL-WP").isEmpty());
        assertTrue(OccupiedTerritories.dataUntil("XXXX", null).isEmpty());
    }

    @Test
    void unreviewedStationInPartlyOccupiedOblastIsAnError() {
        assertThrows(IllegalStateException.class, () -> OccupiedTerritories.dataUntil("XXXX", "UA-14"));
    }

    @Test
    void datesAreOrdered() {
        assertTrue(GnssConstants.OCCUPATION_2014.isBefore(GnssConstants.OCCUPATION_2022));
        assertEquals(LocalDate.of(2014, 2, 20), GnssConstants.OCCUPATION_2014);
    }
}
