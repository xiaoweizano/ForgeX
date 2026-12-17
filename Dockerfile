# ForgeX backend image. The frontend is served by a separate nginx image (frontend.Dockerfile).
FROM maven:3.9-eclipse-temurin-21 AS backend-build

WORKDIR /build

# Cache the dependency download layer separately from the source.
COPY backend/pom.xml backend/mvnw backend/.mvn/ ./backend/
RUN cd backend && chmod +x mvnw && ./mvnw -q -B dependency:go-offline || true

COPY backend/ backend/
RUN cd backend && ./mvnw -q -B clean package -DskipTests

FROM eclipse-temurin:21-jre AS runtime

# ForgeX runs build verification as a subprocess in local mode (ADR-016), so Maven must be present
# inside the runtime image. git serves Git package import pinned to commits (ADR-015). curl serves
# the container health check.
RUN apt-get update \
    && apt-get install -y --no-install-recommends maven git curl \
    && rm -rf /var/lib/apt/lists/*

RUN useradd --system --create-home --shell /usr/sbin/nologin forgex \
    && mkdir -p /data && chown forgex:forgex /data

WORKDIR /app
COPY --from=backend-build /build/backend/forge-app/target/forge-app-*.jar app.jar

USER forgex
EXPOSE 8080
VOLUME ["/data"]

ENV FORGEX_STORAGE_ROOT=/data \
    FORGEX_RUNTIME_MODE=local

HEALTHCHECK --interval=30s --timeout=5s --start-period=45s --retries=3 \
    CMD curl -fsS http://localhost:8080/api/v1/system/health || exit 1

ENTRYPOINT ["java", "-jar", "app.jar"]
