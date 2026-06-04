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

        for (int attempt = 0; attempt < 5; attempt++) {
            double bearing = random.nextDouble() * 360;
            
            double pivotFraction = 0.30 + (attempt * 0.02);
            double pivotDistanceKm = targetKm * pivotFraction;

            double[] pivot1 = calculateDestination(startLat, startLon, bearing, pivotDistanceKm);
            double[] pivot2 = calculateDestination(startLat, startLon, bearing + 120 + random.nextDouble() * 30, pivotDistanceKm);

            RouteResponse leg1 = getPointToPointRoute(startLat, startLon, pivot1[0], pivot1[1]);
            if (leg1.coordinates().isEmpty()) continue;

            RouteResponse leg2 = getPointToPointRoute(pivot1[0], pivot1[1], pivot2[0], pivot2[1]);
            if (leg2.coordinates().isEmpty()) continue;

            RouteResponse leg3 = getPointToPointRoute(pivot2[0], pivot2[1], startLat, startLon);
            if (leg3.coordinates().isEmpty()) continue;

            List<double[]> allCoords = new ArrayList<>(leg1.coordinates());
            allCoords.addAll(leg2.coordinates().subList(1, leg2.coordinates().size()));
            allCoords.addAll(leg3.coordinates().subList(1, leg3.coordinates().size()));

            double totalDistance = leg1.distanceKm() + leg2.distanceKm() + leg3.distanceKm();
            long totalTime = leg1.timeMinutes() + leg2.timeMinutes() + leg3.timeMinutes();

            // Check if within ±15% of target
            if (totalDistance >= targetKm * 0.85 && totalDistance <= targetKm * 1.15) {
                return new RouteResponse(allCoords,
                    Math.round(totalDistance * 100.0) / 100.0,
                    totalTime,
                    "Loop route found (attempt " + (attempt + 1) + ")");
            }
        }

        return new RouteResponse(List.of(), 0, 0,
            "Could not generate a loop within ±15% of " + targetKm + " km after 5 attempts. Try a different distance.");
    }

    private List<double[]> extractCoordinates(PointList points) {
        List<double[]> coords = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            coords.add(new double[]{points.getLat(i), points.getLon(i)});
        }
        return coords;
    }

    /**
     * Calculate a destination point given start lat/lon, bearing (degrees), and distance (km).
     * Uses the Haversine formula.
     */
    private double[] calculateDestination(double lat, double lon, double bearingDeg, double distanceKm) {
        double R = 6371.0; // Earth radius in km
        double lat1 = Math.toRadians(lat);
        double lon1 = Math.toRadians(lon);
        double bearing = Math.toRadians(bearingDeg);
        double d = distanceKm / R;

        double lat2 = Math.asin(Math.sin(lat1) * Math.cos(d) + Math.cos(lat1) * Math.sin(d) * Math.cos(bearing));
        double lon2 = lon1 + Math.atan2(Math.sin(bearing) * Math.sin(d) * Math.cos(lat1),
                Math.cos(d) - Math.sin(lat1) * Math.sin(lat2));

        return new double[]{Math.toDegrees(lat2), Math.toDegrees(lon2)};
    }
}
