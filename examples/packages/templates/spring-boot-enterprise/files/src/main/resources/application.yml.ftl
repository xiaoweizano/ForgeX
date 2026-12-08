spring:
  application:
    name: ${project.artifactId}
  datasource:
    # HikariCP is chosen explicitly because production deployments override the URL, credentials
    # and pool sizing per environment while keeping the same generated wiring.
    type: com.zaxxer.hikari.HikariDataSource
    url: jdbc:h2:mem:${project.artifactId};MODE=PostgreSQL;DB_CLOSE_DELAY=-1
    username: sa
    password: ""
    hikari:
      pool-name: ${project.artifactId}-pool
      maximum-pool-size: 10
      minimum-idle: 2
      connection-timeout: 30000
      idle-timeout: 600000
      max-lifetime: 1800000
  jpa:
    hibernate:
      # Providers contribute JPA entities (authentication, RBAC, audit) whose tables are owned by
      # them; validate would reject them. Use update for the out-of-the-box experience and switch
      # to validate + migrations when the project adopts Flyway/Liquibase.
      ddl-auto: update
    open-in-view: false
    properties:
      hibernate:
        jdbc:
          batch_size: 25
  sql:
    init:
      mode: embedded

server:
  port: ${parameters.serverPort}
  shutdown: graceful
  compression:
    enabled: true

management:
  endpoints:
    web:
      exposure:
        include: health,info
  endpoint:
    health:
      probes:
        enabled: true

logging:
  pattern:
    console: "%d{yyyy-MM-dd'T'HH:mm:ss.SSSXXX} %5p [%X{traceId:-no-trace}] %logger{36} - %msg%n"
