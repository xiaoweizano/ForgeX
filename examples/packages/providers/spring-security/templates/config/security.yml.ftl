server:
  servlet:
    session:
      timeout: ${config.sessionTimeoutMinutes}m
      cookie:
        http-only: true
        same-site: lax
        name: FORGEX_SESSION
forgex:
  auth:
    max-login-attempts: ${config.maxLoginAttempts}
    lock-seconds: ${config.lockSeconds}
    min-password-length: ${config.minPasswordLength}
