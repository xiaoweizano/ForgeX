# Docker Deployment provider

Implements the `docker` capability as opt-in project-root output for long-lived process families:
contributes `Dockerfile`, `.dockerignore` and `docker-compose.yml` through the template's `deploy`
(`root-files`) slot and a README section. The Dockerfile is rendered from the plan's resolved build
system — Maven and Gradle Spring Boot templates run the boot jar on a slim JRE, Go's HTTP service
runs as a static binary on Alpine, the .NET minimal API publishes to the ASP.NET runtime image and
the static TypeScript web app builds with Node and is served by nginx — always as a non-root user
with a real health check. CLI-style scaffolds (`node-ts-service`, `node-ts-event-service`,
`python-pytest-service`) stay out: they exit after startup, so a long-running container would be
misleading. Generation never contacts a Docker daemon; run the generated build/run commands
yourself on a Docker host.
