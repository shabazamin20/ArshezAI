# ── Stage 1: Build ────────────────────────────────────────────────────────────
# Maven + JDK 21 with Alpine for a smaller image
FROM maven:3.9-eclipse-temurin-21-alpine AS build

# Node.js is required by frontend-maven-plugin to compile the React app
RUN apk add --no-cache nodejs npm

WORKDIR /app

# Cache Maven dependencies separately from source code.
# Docker only re-runs this layer when pom.xml changes.
COPY pom.xml .
RUN mvn dependency:go-offline -B

# Copy and build everything
COPY src ./src
COPY frontend ./frontend
RUN mvn package -DskipTests -B

# ── Stage 2: Runtime ──────────────────────────────────────────────────────────
# Slim JRE — no compiler, no build tools in the final image (~120 MB)
FROM eclipse-temurin:21-jre-alpine

# Run as non-root
RUN addgroup -S hragent && adduser -S hragent -G hragent
USER hragent

WORKDIR /app

COPY --from=build /app/target/hr-agent-*.jar app.jar

# Railway sets PORT automatically; default to 8080
EXPOSE 8080

# Health check — Railway restarts the container if this fails 3 times
HEALTHCHECK --interval=30s --timeout=10s --start-period=90s --retries=3 \
    CMD wget -qO- http://localhost:8080/actuator/health | grep -q '"status":"UP"' || exit 1

# -Xmx400m keeps heap under Railway's 512 MB free-tier RAM limit
ENTRYPOINT ["java", "-Xmx400m", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]
