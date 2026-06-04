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
                "Routing error: " + response.getErrors().get(0).getMessage());
        }

        ResponsePath path = response.getBest();
        List<double[]> coordinates = extractCoordinates(path.getPoints());
        double distanceKm = path.getDistance() / 1000.0;
        long timeMinutes = path.getTime() / 60000;

        return new RouteResponse(coordinates,
            Math.round(distanceKm * 100.0) / 100.0,
            timeMinutes,
            "Route found");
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
                    "Loop route found"
                );
            }

            if (diff < smallestDistanceDiff) {
                smallestDistanceDiff = diff;
                bestRoute = new RouteResponse(
                    coordinates,
                    Math.round(distanceKm * 100.0) / 100.0,
                    timeMinutes,
                    "Exact target missed. Showing best alternative loop."
                );
            }
        }

        if (bestRoute != null) {
            return bestRoute;
        }

        return new RouteResponse(List.of(), 0, 0,
            "Could not generate a viable loop route. Try a different start point or distance.");
    }

    private List<double[]> extractCoordinates(PointList points) {
        List<double[]> coords = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            coords.add(new double[]{points.getLat(i), points.getLon(i)});
        }
        return coords;
    }
}