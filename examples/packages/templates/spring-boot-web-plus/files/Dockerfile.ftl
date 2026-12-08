# Multi-stage build for the ${project.name} service.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -q -B dependency:go-offline || true
COPY src ./src
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd --system --create-home --shell /usr/sbin/nologin app
WORKDIR /app
COPY --from=build /workspace/target/*.jar app.jar
USER app
EXPOSE ${parameters.serverPort}
ENTRYPOINT ["java", "-jar", "app.jar"]
