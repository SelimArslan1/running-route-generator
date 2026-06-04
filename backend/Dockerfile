# syntax=docker/dockerfile:1

# ========================
# Stage 1: Build with Maven (cached)
# ========================
FROM maven:3.9-eclipse-temurin-17 AS builder

WORKDIR /app

# Copy only POM first for dependency caching
COPY pom.xml .

# Download dependencies with BuildKit cache mount — survives between builds
RUN --mount=type=cache,target=/root/.m2/repository \
    mvn dependency:go-offline -B

# Copy source and build
COPY src ./src

RUN --mount=type=cache,target=/root/.m2/repository \
    mvn package -DskipTests -B

# ========================
# Stage 2: Runtime
# ========================
FROM eclipse-temurin:17-jre

WORKDIR /app

COPY --from=builder /app/target/*.jar app.jar

RUN mkdir -p /data /graph-cache

ENV GRAPHHOPPER_OSM_FILE=/data/Istanbul.osm.pbf
ENV GRAPHHOPPER_GRAPH_LOCATION=/graph-cache
ENV JAVA_OPTS="-Xmx2g -Xms512m"

EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
