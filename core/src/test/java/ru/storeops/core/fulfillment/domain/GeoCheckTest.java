package ru.storeops.core.fulfillment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** Pure geofence math: haversine distances and fence evaluation. */
class GeoCheckTest {

    private static final double STORE_LAT = 55.751000;
    private static final double STORE_LON = 37.618000;

    @Test
    void samePoint_distanceIsZero() {
        double distance = GeoCheck.distanceMeters(STORE_LAT, STORE_LON, STORE_LAT, STORE_LON);
        assertThat(distance).isCloseTo(0.0, within(0.001));
    }

    @Test
    void oneThousandthOfLatitudeDegree_isAbout111Meters() {
        // 0.001° широты ≈ 111.19 м
        double distance = GeoCheck.distanceMeters(STORE_LAT, STORE_LON, STORE_LAT + 0.001, STORE_LON);
        assertThat(distance).isBetween(111.0, 112.0);
    }

    @Test
    void longitudeShrinksAtHighLatitudes() {
        // 0.001° долготы на широте 55.75 ≈ 63 м (cos(55.75) ≈ 0.563)
        double distance = GeoCheck.distanceMeters(STORE_LAT, STORE_LON, STORE_LAT, STORE_LON + 0.001);
        assertThat(distance).isBetween(62.0, 65.0);
    }

    @Test
    void evaluate_withinRadius_okTrue() {
        var geofence = GeoCheck.evaluate(STORE_LAT + 0.0002, STORE_LON + 0.0002,
                STORE_LAT, STORE_LON, 300);
        assertThat(geofence.ok()).isTrue();
        assertThat(geofence.distanceM()).isNotNull().isLessThanOrEqualTo(300);
    }

    @Test
    void evaluate_exactlyAtRadiusBoundary_isOk() {
        // 0.0027° широты ≈ 300.5 м — берём чуть меньше радиуса
        var geofence = GeoCheck.evaluate(STORE_LAT + 0.00269, STORE_LON, STORE_LAT, STORE_LON, 300);
        assertThat(geofence.ok()).isTrue();
    }

    @Test
    void evaluate_outsideRadius_okFalseWithDistance() {
        var geofence = GeoCheck.evaluate(STORE_LAT + 0.01, STORE_LON, STORE_LAT, STORE_LON, 300);
        assertThat(geofence.ok()).isFalse();
        assertThat(geofence.distanceM()).isGreaterThan(300);
    }

    @Test
    void evaluate_storeWithoutCoordinates_notOkAndNullDistance() {
        var geofence = GeoCheck.evaluate(STORE_LAT, STORE_LON, null, null, 300);
        assertThat(geofence.ok()).isFalse();
        assertThat(geofence.distanceM()).isNull();
    }
}
