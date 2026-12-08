# Embedded H2 database profile for the test JVM. Profile-specific configuration merges over the
# main application.yml, so provider schema locations and MyBatis-Plus settings keep working while
# the datasource switches to an in-memory database. Activate with @ActiveProfiles("test").
spring:
  datasource:
    url: jdbc:h2:mem:${project.artifactId}-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1
    driver-class-name: org.h2.Driver
    username: sa
    password: ""
  sql:
    init:
      mode: embedded
