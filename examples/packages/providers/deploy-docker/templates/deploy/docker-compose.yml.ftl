<#assign serverPort = (parameters.serverPort)!8080>
services:
  app:
    build: .
    restart: unless-stopped
<#if project.buildSystem == "go">
    ports:
      - "8080:8080"
<#else>
    ports:
      - "${serverPort}:${serverPort}"
    environment:
      JAVA_OPTS: "-XX:MaxRAMPercentage=75"
</#if>
