spring:
  sql:
    init:
      schema-locations:
        - classpath:schema.sql
        - classpath:schema-rbac.sql
forgex:
  rbac:
    permission-cache-seconds: ${config.permissionCacheSeconds}
    admin-permission: "${config.adminPermission}"
