spring:
  application:
    name: ${project.artifactId}
  datasource:
    url: jdbc:h2:mem:${project.artifactId};MODE=PostgreSQL;DB_CLOSE_DELAY=-1
    username: sa
    password: ""
  jpa:
    hibernate:
      ddl-auto: update
    open-in-view: false
  sql:
    init:
      mode: embedded

server:
  port: ${parameters.serverPort}