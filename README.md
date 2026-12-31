# transfer-platform

Money transfer platform built as a set of microservices (Java 25, Spring Boot 4, Maven).

## Requirements

- [Platform requirements](docs/requirements.md): business scenarios and rules shared by all services
- [account-service](docs/services/account-service.md): functional and non-functional requirements, data model
- [transfer-service](docs/services/transfer-service.md): transfer saga, statuses, functional and non-functional requirements, data model

## Modules

| Module | Port | Purpose | Docs |
|---|---|---|---|
| account-service | 8081 | Accounts and double-entry ledger (Liquibase) | [requirements](docs/services/account-service.md) |
| transfer-service | 8082 | Transfer orchestration, saga (Liquibase) | [requirements](docs/services/transfer-service.md) |

## Run locally

```bash
docker compose up -d
./mvnw -pl account-service spring-boot:run

# in another terminal
./mvnw -pl transfer-service spring-boot:run

curl http://localhost:8081/actuator/health
curl http://localhost:8082/actuator/health
```

## Build and test

```bash
./mvnw clean verify
```

Integration tests use Testcontainers and need Docker running.
