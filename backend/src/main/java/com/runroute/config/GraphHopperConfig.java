package com.runroute.config;

import com.graphhopper.GraphHopper;
import com.graphhopper.config.LMProfile;
import com.graphhopper.config.Profile;
import com.graphhopper.util.CustomModel;
import com.graphhopper.json.Statement;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GraphHopperConfig {

    private static final Logger log = LoggerFactory.getLogger(GraphHopperConfig.class);

    @Value("${graphhopper.osm.file}")
    private String osmFile;

    @Value("${graphhopper.graph.location}")
    private String graphLocation;

    private GraphHopper hopperInstance;

    @Bean
    public GraphHopper graphHopper() {
        log.info("Initializing GraphHopper with OSM file: {}", osmFile);
        GraphHopper hopper = new GraphHopper();
        hopper.setOSMFile(osmFile);
        hopper.setGraphHopperLocation(graphLocation);

        CustomModel footModel = new CustomModel();
        footModel.addToSpeed(Statement.If("true", Statement.Op.LIMIT, "5"));
        footModel.addToPriority(Statement.If("road_class == MOTORWAY", Statement.Op.MULTIPLY, "0"));
        footModel.addToPriority(Statement.If("road_class == TRUNK", Statement.Op.MULTIPLY, "0"));
        // Block sea crossings: ferry routes and any other water-based road environments
        footModel.addToPriority(Statement.If("road_environment == FERRY", Statement.Op.MULTIPLY, "0"));
        footModel.addToPriority(Statement.If("road_environment == OTHER", Statement.Op.MULTIPLY, "0"));

        hopper.setEncodedValuesString("road_class,road_class_link,road_environment,max_speed,road_access,foot_network,surface");

        hopper.setProfiles(
            new Profile("foot").setCustomModel(footModel).setWeighting("custom")
        );

        // LM (Landmark) profile is required for the round_trip algorithm.
        // CH (Contraction Hierarchies) does not support round_trip routing.
        hopper.getLMPreparationHandler().setLMProfiles(new LMProfile("foot"));

        hopper.importOrLoad();
        this.hopperInstance = hopper;
        log.info("GraphHopper initialized successfully");
        return hopper;
    }

    @PreDestroy
    public void close() {
        if (hopperInstance != null) {
            log.info("Shutting down GraphHopper...");
            hopperInstance.close();
        }
    }
}
