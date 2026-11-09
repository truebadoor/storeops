package ru.storeops.core.fulfillment.domain;

/**
 * Pure geofence math (haversine) — no Spring, unit-testable in isolation.
 */
public final class GeoCheck {

    /** Mean Earth radius, meters. */
    public static final double EARTH_RADIUS_M = 6_371_000.0;

    private GeoCheck() {
    }

    /** Distance between two WGS84 points, meters (haversine formula). */
    public static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_M * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    /**
     * Geofence evaluation: ok = distance &lt;= radius. Outside the radius the visit is still
     * created with geofenceOk=false (не блокирует чек-ин, попадает в отчёт). Without store
     * coordinates the fence cannot be verified — ok=false, distance=null.
     */
    public static Geofence evaluate(double latitude, double longitude, Double storeLatitude,
                                    Double storeLongitude, int radiusM) {
        if (storeLatitude == null || storeLongitude == null) {
            return new Geofence(false, null);
        }
        int distance = (int) Math.round(distanceMeters(latitude, longitude, storeLatitude, storeLongitude));
        return new Geofence(distance <= radiusM, distance);
    }

    /** Result of the fence check: ok flag and computed distance (nullable). */
    public record Geofence(boolean ok, Integer distanceM) {
    }
}
