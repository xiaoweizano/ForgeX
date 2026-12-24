<#assign serverPort = (parameters.serverPort)!8080>
## Container deployment

This project includes a multi-stage `Dockerfile`, a `.dockerignore` and a `docker-compose.yml`
generated for its `${project.buildSystem}` build system. Build and run it locally with:

```sh
docker build -t ${project.artifactId} .
docker run --rm -p ${serverPort}:${serverPort} ${project.artifactId}
```

or with Compose:

```sh
docker compose up --build
```
