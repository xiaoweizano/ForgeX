# Operations runbook for ${project.name}

Keep this runbook current when operational behavior changes.

## Health

- `GET /actuator/health` — add the actuator dependency if you enable it.

## Local run

```bash
mvn spring-boot:run
```
