spring:
  application:
    name: ${project.artifactId}
  datasource:
<#if ((parameters.database)!"h2") == "mysql">
    # MySQL database profile. Replace the local connection details through your deployment
    # configuration; credentials should come from the environment in real deployments.
    url: jdbc:mysql://localhost:3306/${project.artifactId}
    driver-class-name: com.mysql.cj.jdbc.Driver
    username: root
    password: ""
  sql:
    init:
      mode: always
<#else>
    url: jdbc:h2:mem:${project.artifactId};MODE=PostgreSQL;DB_CLOSE_DELAY=-1
    username: sa
    password: ""
  sql:
    init:
      mode: embedded
</#if>

mybatis-plus:
  configuration:
    map-underscore-to-camel-case: true
  global-config:
    banner: false

server:
  port: ${parameters.serverPort}
