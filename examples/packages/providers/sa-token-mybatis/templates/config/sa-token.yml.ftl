spring:
  sql:
    init:
      schema-locations:
        - classpath:schema.sql
        - classpath:schema-sa-token.sql
sa-token:
  token-name: "${config.tokenName}"
  timeout: ${config.timeoutSeconds}
  is-concurrent: false
  is-share: false
  token-style: uuid
  is-log: false
forgex:
  auth:
    max-login-attempts: ${config.maxLoginAttempts}
    lock-seconds: ${config.lockSeconds}
    min-password-length: ${config.minPasswordLength}
