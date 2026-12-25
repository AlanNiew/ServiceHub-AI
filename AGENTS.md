# Repository Guidelines

## Project Structure & Modules

This is a Java 17 Spring Boot service built with Maven. Application code is under `src/main/java/com/example/ai`, organized by feature (such as `order`, `knowledge`, `rag`, and `tool`) with shared infrastructure in `common`. Runtime configuration, prompt templates, knowledge documents, and Flyway SQL migrations live under `src/main/resources` (`application*.yml`, `prompts/`, `knowledge/`, and `db/migration/`). Maven output is written to `target/`. There is currently no `src/test` tree; add tests there as features are introduced.

## Build, Test, and Run

- `mvn clean package` — compile and package the application from a clean build.
- `mvn test` — run the Maven/Spring Boot test suite.
- `mvn spring-boot:run` — launch locally using the default Spring profile and configured dependencies.
- `mvn spring-boot:run -Dspring-boot.run.profiles=dev` — use the development profile.

Provide required database, Redis, and AI provider settings through local environment/configuration; do not commit credentials.

## Coding Style & Naming

Use Java 17 conventions and four spaces for indentation. Keep packages lowercase and feature-oriented (`com.example.ai.<feature>`); use `UpperCamelCase` for classes, `lowerCamelCase` for methods and fields, and descriptive names. Follow nearby Spring patterns: controllers handle HTTP boundaries, services own business logic, and mappers handle persistence. Keep resource filenames descriptive; Flyway migrations must follow `V<number>__description.sql` (for example, `V7__add_order_index.sql`).

## Testing Guidelines

Use the Spring Boot test stack from `spring-boot-starter-test` and `spring-security-test`. Place tests in `src/test/java` using the same package structure as production code; name classes `*Test` and methods for the behavior being checked. Run `mvn test` before submitting changes. No coverage threshold or formatter/linter is configured in `pom.xml`.

## Commits and Pull Requests

The Git history has no commits yet, so no established commit message convention is available. Use concise imperative subjects (for example, `Add order lookup validation`). Pull requests should summarize behavior and rationale, list validation performed, link related issues when applicable, and include request/response examples or screenshots for API or UI-visible changes.

## Configuration and Data Safety

Keep secrets out of tracked YAML and prompt/knowledge files. Treat migrations as append-only: add a new versioned migration rather than editing an applied migration. Review changes to prompts and knowledge documents for customer impact and prompt-injection safety.
