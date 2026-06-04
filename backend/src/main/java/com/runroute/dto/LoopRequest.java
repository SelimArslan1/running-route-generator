package com.runroute.dto;

public record LoopRequest(
    double startLat,
    double startLon,
    double targetDistanceKm
) {}
