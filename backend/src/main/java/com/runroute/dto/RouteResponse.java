package com.runroute.dto;

import java.util.List;

public record RouteResponse(
    List<double[]> coordinates,
    double distanceKm,
    long timeMinutes,
    String message,
    String googleMapsUrl
) {}
