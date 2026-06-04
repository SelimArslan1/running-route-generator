package com.runroute.service;

import com.graphhopper.GHRequest;
import com.graphhopper.GHResponse;
import com.graphhopper.GraphHopper;
import com.graphhopper.ResponsePath;
import com.graphhopper.util.PointList;
import com.runroute.dto.LoopRequest;
import com.runroute.dto.RouteResponse;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.StringJoiner;

@Service
public class RoutingService {

    private final GraphHopper graphHopper;
    private final Random random = new Random();

    // For Google maps export
    private static final int NUM_PIVOTS = 8;

    public RoutingService(GraphHopper graphHopper) {
        this.graphHopper = graphHopper;
    }

    public RouteResponse getPointToPointRoute(double startLat, double startLon,
                                               double endLat,   double endLon) {
        GHRequest request = new GHRequest(startLat, startLon, endLat, endLon)
                .setProfile("foot")
                .setLocale(Locale.US);

        GHResponse response = graphHopper.route(request);
        if (response.hasErrors()) {
            return new RouteResponse(List.of(), 0, 0,
                "Routing error: " + response.getErrors().get(0).getMessage(), null);
        }

        ResponsePath path       = response.getBest();
        List<double[]> coords   = extractCoordinates(path.getPoints());
        double distanceKm       = path.getDistance() / 1000.0;
        long   timeMinutes      = path.getTime() / 60000;

        double[] origin = coords.get(0);
        double[] dest   = coords.get(coords.size() - 1);
        String mapsUrl  = buildGoogleMapsUrl(origin, dest, List.of());

        return new RouteResponse(coords,
            Math.round(distanceKm * 100.0) / 100.0,
            timeMinutes,
            "Route found",
            mapsUrl);
    }

    public RouteResponse getLoopRoute(LoopRequest request) {
        double startLat = request.startLat();
        double startLon = request.startLon();
        double targetKm = request.targetDistanceKm();

        // Geometry: NUM_PIVOTS points equally spaced on a circle of radius R.
        // Chord between adjacent pivots = 2R·sin(π/N).
        // Total perimeter ≈ N · 2R·sin(π/N).
        // Solving for R: R = targetKm / (N · 2·sin(π/N))
        // For N=8: factor = 1/(8·2·sin(π/8)) ≈ 1/(8·0.7654) ≈ 0.1634
        // Roads are longer than straight-line chords, so we start a bit smaller.
        double currentScaleFactor = 0.13;

        RouteResponse bestRoute          = null;
        double        smallestDiff       = Double.MAX_VALUE;
        int           maxAttempts        = 15;
        double        angleStep          = 360.0 / NUM_PIVOTS;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            double baseBearing    = random.nextDouble() * 360;
            double pivotRadiusKm  = targetKm * currentScaleFactor;

            double[][] targetPivots = new double[NUM_PIVOTS][];
            for (int i = 0; i < NUM_PIVOTS; i++) {
                targetPivots[i] = calculateDestination(
                    startLat, startLon,
                    baseBearing + i * angleStep,
                    pivotRadiusKm
                );
            }

            List<List<double[]>> legCoords = new ArrayList<>();
            boolean failed = false;

            RouteResponse first = getPointToPointRoute(
                startLat, startLon, targetPivots[0][0], targetPivots[0][1]);
            if (first.coordinates().isEmpty()) { failed = true; }
            else legCoords.add(first.coordinates());

            if (!failed) {
                for (int i = 0; i < NUM_PIVOTS - 1; i++) {
                    RouteResponse leg = getPointToPointRoute(
                        targetPivots[i][0], targetPivots[i][1],
                        targetPivots[i + 1][0], targetPivots[i + 1][1]);
                    if (leg.coordinates().isEmpty()) { failed = true; break; }
                    legCoords.add(leg.coordinates());
                }
            }

            if (!failed) {
                RouteResponse last = getPointToPointRoute(
                    targetPivots[NUM_PIVOTS - 1][0], targetPivots[NUM_PIVOTS - 1][1],
                    startLat, startLon);
                if (last.coordinates().isEmpty()) { failed = true; }
                else legCoords.add(last.coordinates());
            }

            if (failed) continue;

            List<double[]> allCoords = new ArrayList<>(legCoords.get(0));
            for (int i = 1; i < legCoords.size(); i++) {
                List<double[]> leg = legCoords.get(i);
                allCoords.addAll(leg.subList(1, leg.size())); // skip duplicate junction point
            }

            List<double[]> snappedPivots = new ArrayList<>();
            for (int i = 0; i < NUM_PIVOTS; i++) {
                List<double[]> leg = legCoords.get(i);
                snappedPivots.add(leg.get(leg.size() - 1));
            }

            double totalKm = 0;
            for (List<double[]> leg : legCoords) {
                totalKm += legDistanceKm(leg);
            }

            double diff = Math.abs(totalKm - targetKm);
            if (diff < smallestDiff) {
                smallestDiff = diff;
                double[] origin = allCoords.get(0);
                String mapsUrl = buildGoogleMapsUrl(origin, origin, snappedPivots);
                bestRoute = new RouteResponse(
                    allCoords,
                    Math.round(totalKm * 100.0) / 100.0,
                    estimateTimeMinutes(totalKm),
                    diff == 0 ? "Loop route found" : "Exact target missed. Showing best alternative loop.",
                    mapsUrl
                );
            }

            // Accept immediately if within ±15 %
            if (totalKm >= targetKm * 0.85 && totalKm <= targetKm * 1.15) {
                double[] origin = allCoords.get(0);
                String mapsUrl = buildGoogleMapsUrl(origin, origin, snappedPivots);
                return new RouteResponse(
                    allCoords,
                    Math.round(totalKm * 100.0) / 100.0,
                    estimateTimeMinutes(totalKm),
                    "Loop route found",
                    mapsUrl
                );
            }

            // Adapt scale factor for next attempt
            double errorRatio = targetKm / totalKm;
            errorRatio = Math.max(0.5, Math.min(1.5, errorRatio));
            currentScaleFactor *= errorRatio;
        }

        if (bestRoute != null) return bestRoute;

        return new RouteResponse(List.of(), 0, 0,
            "Could not generate a viable loop route. Try a different start point or distance.", null);
    }

    /**
     * Builds a Google Maps walking-mode URL.
     *
     * @param origin     [lat, lon] of the starting point
     * @param destination [lat, lon] of the ending point (same as origin for loops)
     * @param waypoints  ordered list of intermediate [lat, lon] pivot coordinates
     */
    private String buildGoogleMapsUrl(double[] origin, double[] destination,
                                       List<double[]> waypoints) {
        String base = String.format(Locale.US,
            "https://www.google.com/maps/dir/?api=1&origin=%.6f,%.6f&destination=%.6f,%.6f&travelmode=walking",
            origin[0], origin[1], destination[0], destination[1]);

        if (waypoints.isEmpty()) return base;

        StringJoiner wj = new StringJoiner("|");
        for (double[] wp : waypoints) {
            wj.add(String.format(Locale.US, "%.6f,%.6f", wp[0], wp[1]));
        }
        return base + "&waypoints=" + wj;
    }

    /** Haversine distance (km) along a polyline. */
    private double legDistanceKm(List<double[]> coords) {
        double total = 0;
        for (int i = 1; i < coords.size(); i++) {
            total += haversineKm(coords.get(i - 1), coords.get(i));
        }
        return total;
    }

    private double haversineKm(double[] a, double[] b) {
        double R = 6371.0;
        double dLat = Math.toRadians(b[0] - a[0]);
        double dLon = Math.toRadians(b[1] - a[1]);
        double sinLat = Math.sin(dLat / 2);
        double sinLon = Math.sin(dLon / 2);
        double h = sinLat * sinLat
                 + Math.cos(Math.toRadians(a[0])) * Math.cos(Math.toRadians(b[0]))
                 * sinLon * sinLon;
        return 2 * R * Math.asin(Math.sqrt(h));
    }

    /** Estimate running time at a default pace of 6 min/km. */
    private long estimateTimeMinutes(double distanceKm) {
        return Math.round(distanceKm * 6);
    }

    private double[] calculateDestination(double lat, double lon,
                                           double bearingDeg, double distanceKm) {
        double R       = 6371.0;
        double lat1    = Math.toRadians(lat);
        double lon1    = Math.toRadians(lon);
        double bearing = Math.toRadians(bearingDeg);
        double d       = distanceKm / R;

        double lat2 = Math.asin(
            Math.sin(lat1) * Math.cos(d)
          + Math.cos(lat1) * Math.sin(d) * Math.cos(bearing)
        );
        double lon2 = lon1 + Math.atan2(
            Math.sin(bearing) * Math.sin(d) * Math.cos(lat1),
            Math.cos(d) - Math.sin(lat1) * Math.sin(lat2)
        );
        return new double[]{Math.toDegrees(lat2), Math.toDegrees(lon2)};
    }

    private List<double[]> extractCoordinates(PointList points) {
        List<double[]> coords = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            coords.add(new double[]{points.getLat(i), points.getLon(i)});
        }
        return coords;
    }
}