package com.runroute.controller;

import com.runroute.dto.LoopRequest;
import com.runroute.dto.RouteResponse;
import com.runroute.service.RoutingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/routes")
public class RouteController {

    private final RoutingService routingService;

    public RouteController(RoutingService routingService) {
        this.routingService = routingService;
    }

    @GetMapping("/point-to-point")
    public ResponseEntity<RouteResponse> pointToPoint(
            @RequestParam double startLat,
            @RequestParam double startLon,
            @RequestParam double endLat,
            @RequestParam double endLon) {
        RouteResponse response = routingService.getPointToPointRoute(startLat, startLon, endLat, endLon);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/loop")
    public ResponseEntity<RouteResponse> loopRoute(@RequestBody LoopRequest request) {
        RouteResponse response = routingService.getLoopRoute(request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("Running Route Generator is up!");
    }
}
