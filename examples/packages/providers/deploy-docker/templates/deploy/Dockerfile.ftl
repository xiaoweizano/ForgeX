<#assign serverPort = (parameters.serverPort)!8080>
<#if project.buildSystem == "maven">
# Multi-stage build: compile with Maven, run on a slim JRE as a non-root user.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -q -B -ntp dependency:go-offline
COPY src ./src
RUN mvn -q -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd --system --create-home --shell /usr/sbin/nologin app
WORKDIR /app
COPY --from=build /workspace/target/*.jar app.jar
USER app
EXPOSE ${serverPort}
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
  CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/${serverPort}"]
ENTRYPOINT ["java", "-jar", "app.jar"]
<#elseif project.buildSystem == "gradle">
# Multi-stage build: compile with Gradle, run on a slim JRE as a non-root user.
FROM gradle:8.14-jdk21 AS build
WORKDIR /workspace
COPY . .
RUN gradle --no-daemon -q build -x test

FROM eclipse-temurin:21-jre
RUN useradd --system --create-home --shell /usr/sbin/nologin app
WORKDIR /app
COPY --from=build /workspace/build/libs/*.jar app.jar
USER app
EXPOSE ${serverPort}
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
  CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/${serverPort}"]
ENTRYPOINT ["java", "-jar", "app.jar"]
<#elseif project.buildSystem == "go">
# Multi-stage build: compile the Go binary, run it on a minimal Alpine image.
FROM golang:1.22-alpine AS build
WORKDIR /src
COPY . .
RUN go build -o /out/service .

FROM alpine:3.20
RUN adduser -D -H app
WORKDIR /app
COPY --from=build /out/service /app/service
USER app
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=5s --retries=3 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/greet || exit 1
ENTRYPOINT ["/app/service"]
<#elseif project.buildSystem == "dotnet">
# Multi-stage build: publish the .NET app, run on the ASP.NET runtime as a non-root user.
FROM mcr.microsoft.com/dotnet/sdk:10.0 AS build
WORKDIR /src
COPY . .
RUN dotnet publish -c Release -o /out --nologo

FROM mcr.microsoft.com/dotnet/aspnet:10.0
WORKDIR /app
COPY --from=build /out .
ENV ASPNETCORE_URLS=http://0.0.0.0:${serverPort}
USER $APP_UID
EXPOSE ${serverPort}
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/${serverPort}"]
ENTRYPOINT ["dotnet", "${project.artifactId}.dll"]
<#elseif project.buildSystem == "npm">
# Multi-stage build: compile TypeScript with the pinned compiler, serve the static site with nginx.
FROM node:22-alpine AS build
WORKDIR /workspace
COPY package.json tsconfig.json index.html ./
COPY src ./src
RUN npm install --no-audit --no-fund --no-progress && npm run build

FROM nginxinc/nginx-unprivileged:1.27-alpine
WORKDIR /usr/share/nginx/html
COPY --from=build /workspace/index.html ./index.html
COPY --from=build /workspace/dist ./dist
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=5s --retries=3 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/ || exit 1
</#if>
