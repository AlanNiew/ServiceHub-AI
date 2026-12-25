# AI Customer Service

Java 17 / Spring Boot service for customer support chat, knowledge retrieval, order and logistics lookup, and after-sales approval workflows.

## Run locally

Requirements: JDK 17 and Maven 3.9+.

```bash
mvn spring-boot:run
```

The default `dev` profile uses a local H2 database, in-memory cache/vector store, and local AI provider, so the application can start without external services. It seeds local-only accounts `demo_customer`, `demo_agent`, and `demo_admin` (password `Demo123456`) and 20 example orders on first start. Set `AI_PROVIDER`, `AI_API_KEY`, and related variables to use a hosted model. API docs are available at `/swagger-ui.html`; health is at `/actuator/health`.

## Start dependencies with Docker

```bash
docker compose up -d mysql redis qdrant
mvn spring-boot:run -Dspring-boot.run.profiles=prod
```

Copy `.env.example` to `.env` and replace its sample values before using Compose. Set `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `REDIS_HOST`, `QDRANT_URL`, and a strong `JWT_SECRET` for the production profile; production startup fails if the JWT secret is missing, and demo data is disabled by default. For authenticated Redis or Qdrant deployments, set `REDIS_PASSWORD` and `QDRANT_API_KEY`. Configure hosted chat and embedding models with `AI_PROVIDER`, `AI_API_KEY`, `AI_MODEL`, `EMBEDDING_PROVIDER`, `EMBEDDING_MODEL`, and `EMBEDDING_DIMENSIONS`. To build and start the app container, Nginx proxy, and monitoring stack, run `docker compose --profile app up --build`. Nginx listens on port 80 and disables buffering for SSE. In the production profile, `/actuator/health` includes Qdrant readiness; dependency error details stay hidden from public health responses. Prometheus is at `:9090`, Grafana at `:3000`; set `GRAFANA_ADMIN_PASSWORD` outside local development.

## Build and tests

```bash
mvn clean package
mvn test
```

Database schema changes belong in new Flyway migrations under `src/main/resources/db/migration`, named `V<number>__description.sql`. Main code is organized by feature under `src/main/java/com/example/ai`; configuration, prompts, and seed knowledge live under `src/main/resources`.

Order list requests accept `status`, `fromDate`, and `toDate` (`YYYY-MM-DD`) filters, for example `GET /api/orders?status=COMPLETED&fromDate=2026-12-01&toDate=2026-12-25`. The product catalog is stored in `product_catalog`; demo order items use matching catalog IDs.

Knowledge bases can be listed with `GET /api/knowledge/bases` and created by an admin with `POST /api/knowledge/bases`. Pass `baseId` when uploading a document, listing documents, searching (`GET /api/knowledge/search?query=...&baseId=...`), or calling `POST /api/rag/query` to scope retrieval to one enabled base. Searches without `baseId` span all enabled bases.

See [architecture](docs/architecture.md) for module boundaries and flows, [demo steps](docs/demo-script.md) for an end-to-end walkthrough, [RAG evaluation results](docs/rag-evaluation.md) for the 30-question benchmark, [project retrospective](docs/project-retrospective.md), and [resume project description](docs/resume-project-description.md). `scripts/backup-database.sh` / `scripts/restore-database.sh` provide compressed MySQL backup and restore. Set `MYSQL_PASSWORD`, and override `MYSQL_CONTAINER` if your Compose-generated container name differs. Test restores against a disposable database before relying on a backup.
