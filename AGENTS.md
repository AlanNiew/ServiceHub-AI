# Repository Guidelines

## Project Structure & Modules

This is a Java 17 / Spring Boot modular monolith built with Maven. Production code is under `src/main/java/com/example/ai`, grouped by feature (`auth`, `order`, `aftersales`, `chat`, `agent`, `knowledge`, `rag`, and `tool`); shared API, security, cache, configuration, and tracing code lives in `common`. Configuration, prompt templates, bundled knowledge documents, and append-only Flyway migrations are in `src/main/resources`. Tests mirror production packages under `src/test/java`; RAG evaluation data is in `src/test/resources`. Operational files are in `docker/`, `scripts/`, and `docs/`.

## Build, Test, and Development Commands

- `mvn spring-boot:run` — run locally with the default `dev` profile and local AI, H2, in-memory cache, and vector store.
- `mvn test` — run unit and Spring integration tests.
- `mvn clean verify` — clean, test, and package the executable jar.
- `docker compose --profile app up --build` — start the containerized application, dependencies, Nginx, and monitoring; copy `.env.example` to `.env` and set local secrets first.
- `mvn -Dtest=RagEvaluationTest test` — run the 30-question local retrieval evaluation.

## Coding Style & Naming

Use four spaces in Java and YAML. Keep packages lowercase and feature-oriented, classes in `UpperCamelCase`, and methods/fields in `lowerCamelCase`. Keep HTTP validation in controllers, business rules in services, and persistence in MyBatis mappers. Use constructor injection and follow nearby Spring patterns. Name migrations `V<number>__description.sql`; never edit a migration that may already have run.

## Testing Guidelines

Use JUnit 5, Mockito, and Spring Boot Test from `spring-boot-starter-test`. Name test classes `*Test` and cover normal, invalid, boundary, permission, and idempotency cases where relevant. Run `mvn clean verify` before submitting. There is no configured coverage threshold or formatter/linter.

## Commits and Pull Requests

Recent commits use concise imperative English subjects, such as `Add order date filters and product catalog seed`. Keep each commit focused. Pull requests should explain behavior and rationale, list validation commands and results, link related issues when applicable, and include API examples for endpoint changes.

## Configuration and Data Safety

Do not commit `.env` files, credentials, or real customer data. Use environment variables for secrets; production requires a strong JWT secret and disables demo data. Treat prompt and knowledge changes as customer-facing behavior and review them for prompt-injection risks.
