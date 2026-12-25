<#assign serverPort = (parameters.serverPort)!8080>
<#if project.buildSystem == "npm">
<#assign containerPort = 8080>
<#else>
<#assign containerPort = serverPort>
</#if>
## Container deployment

This project includes a multi-stage `Dockerfile`, a `.dockerignore` and a `docker-compose.yml`
generated for its `${project.buildSystem}` build system. Build and run it locally with:

```sh
docker build -t ${project.artifactId} .
docker run --rm -p ${serverPort}:${containerPort} ${project.artifactId}
```

or with Compose:

```sh
docker compose up --build
```
