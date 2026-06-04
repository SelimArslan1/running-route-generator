package com.runroute.service;

import com.graphhopper.GHRequest;
import com.graphhopper.GHResponse;
import com.graphhopper.GraphHopper;
import com.graphhopper.ResponsePath;
import com.graphhopper.util.Parameters;
import com.graphhopper.util.PointList;
import com.graphhopper.util.shapes.GHPoint;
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

    public RoutingService(GraphHopper graphHopper) {
        this.graphHopper = graphHopper;
    }

    public RouteResponse getPointToPointRoute(double startLat, double startLon, double endLat, double endLon) {
        GHRequest request = new GHRequest(startLat, startLon, endLat, endLon)
                .setProfile("foot")
                .setLocale(Locale.US);

        GHResponse response = graphHopper.route(request);

        if (response.hasErrors()) {
            return new RouteResponse(List.of(), 0, 0,
                "Routing error: " + response.getErrors().get(0).getMessage(), null);
        }

        ResponsePath path = response.getBest();
        List<double[]> coordinates = extractCoordinates(path.getPoints());
        double distanceKm = path.getDistance() / 1000.0;
        long timeMinutes = path.getTime() / 60000;
        String mapsUrl = buildGoogleMapsUrl(coordinates, false);

        return new RouteResponse(coordinates,
            Math.round(distanceKm * 100.0) / 100.0,
            timeMinutes,
            "Route found",
            mapsUrl);
    }

    public RouteResponse getLoopRoute(LoopRequest request) {
        double startLat = request.startLat();
        double startLon = request.startLon();
        double targetKm = request.targetDistanceKm();
        double targetMeters = targetKm * 1000.0;

        RouteResponse bestRoute = null;
        double smallestDistanceDiff = Double.MAX_VALUE;

        // Try multiple random seeds — the round_trip algorithm uses the seed to vary
        // the generated circular path. We pick the result closest to the target distance.
        int numSeeds = 10;
        for (int i = 0; i < numSeeds; i++) {
            long seed = random.nextLong();

            GHRequest ghRequest = new GHRequest()
                    .setPoints(List.of(new GHPoint(startLat, startLon)))
                    .setProfile("foot")
                    .setAlgorithm(Parameters.Algorithms.ROUND_TRIP)
                    .setLocale(Locale.US);

            ghRequest.putHint(Parameters.Algorithms.RoundTrip.DISTANCE, targetMeters);
            ghRequest.putHint(Parameters.Algorithms.RoundTrip.SEED,     seed);
            ghRequest.putHint("round_trip.num_of_points", 5);

            GHResponse ghResponse = graphHopper.route(ghRequest);
            if (ghResponse.hasErrors()) continue;

            ResponsePath path = ghResponse.getBest();
            if (path == null || path.getPoints().isEmpty()) continue;

            List<double[]> coordinates = extractCoordinates(path.getPoints());
            double distanceKm = path.getDistance() / 1000.0;
            long timeMinutes  = path.getTime() / 60000;

            double diff = Math.abs(distanceKm - targetKm);

            // Accept immediately if within ±15% of target
            if (distanceKm >= targetKm * 0.85 && distanceKm <= targetKm * 1.15) {
                return new RouteResponse(
                    coordinates,
                    Math.round(distanceKm * 100.0) / 100.0,
                    timeMinutes,
                    "Loop route found",
                    buildGoogleMapsUrl(coordinates, true)
                );
            }

            if (diff < smallestDistanceDiff) {
                smallestDistanceDiff = diff;
                bestRoute = new RouteResponse(
                    coordinates,
                    Math.round(distanceKm * 100.0) / 100.0,
                    timeMinutes,
                    "Exact target missed. Showing best alternative loop.",
                    buildGoogleMapsUrl(coordinates, true)
                );
            }
        }

        if (bestRoute != null) {
            return bestRoute;
        }

        return new RouteResponse(List.of(), 0, 0,
            "Could not generate a viable loop route. Try a different start point or distance.", null);
    }

    /**
     * Builds a Google Maps walking-mode URL from a coordinate list.
     * Google Maps supports a maximum of 8 intermediate waypoints in the URL.
     * We evenly subsample the coordinates (excluding origin and destination)
     * so the full route shape is approximated without exceeding the limit.
     *
     * @param coords  full list of [lat, lon] pairs
     * @param isLoop  if true, origin == destination (circular route)
     */
    private String buildGoogleMapsUrl(List<double[]> coords, boolean isLoop) {
        if (coords == null || coords.size() < 2) return null;

        double[] origin = coords.get(0);
        double[] destination = isLoop ? coords.get(0) : coords.get(coords.size() - 1);

        // Sample up to 8 evenly-spaced intermediate points (Google Maps URL limit)
        int maxWaypoints = 8;
        // Exclude index 0 (origin) and, for loop, also the very last point (same as origin)
        int innerSize = isLoop ? coords.size() - 1 : coords.size() - 2;
        StringJoiner waypoints = new StringJoiner("|");

        if (innerSize > 0) {
            int step = Math.max(1, innerSize / maxWaypoints);
            for (int i = 1; i <= innerSize && waypoints.length() < maxWaypoints * 20; i += step) {
                double[] pt = coords.get(i);
                waypoints.add(String.format(Locale.US, "%.6f,%.6f", pt[0], pt[1]));
                if (waypoints.toString().split("\\|", -1).length >= maxWaypoints) break;
            }
        }

        String base = String.format(Locale.US,
            "https://www.google.com/maps/dir/?api=1&origin=%.6f,%.6f&destination=%.6f,%.6f&travelmode=walking",
            origin[0], origin[1], destination[0], destination[1]);

        return waypoints.length() > 0 ? base + "&waypoints=" + waypoints : base;
    }

    private List<double[]> extractCoordinates(PointList points) {
        List<double[]> coords = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            coords.add(new double[]{points.getLat(i), points.getLon(i)});
        }
        return coords;
    }
}