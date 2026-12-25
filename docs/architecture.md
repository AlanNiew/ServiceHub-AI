# Architecture

The application is a modular monolith. Spring MVC controllers expose REST and SSE endpoints; feature services own business rules; MyBatis mappers persist data in MySQL. The order feature keeps item snapshots and a separate product catalog. Flyway applies schema changes at startup. Redis backs production cache and rate limits, while local development uses H2 and in-memory adapters.

```mermaid
flowchart LR
    Client --> Nginx --> API[Spring Boot API]
    API --> Auth[Auth and Security]
    API --> Business[Order, Logistics, Aftersales]
    API --> Chat[Chat and Agent]
    Chat --> Tools[Validated Business Tools]
    Chat --> RAG[Knowledge and RAG]
    Business --> MySQL[(MySQL)]
    Chat --> MySQL
    RAG --> Qdrant[(Qdrant)]
    API --> Redis[(Redis)]
    API --> Prometheus[Prometheus metrics]
```

## Important flows

- **Chat:** authenticate, load the caller's session, classify/answer, validate any tool request against the authenticated principal, persist messages and tool traces, and return a response or SSE events.
- **Knowledge:** manage multiple enabled knowledge bases, parse and chunk documents, persist metadata and chunks, generate embeddings in bounded batches, and scope searches to published documents in the requested base. The model response carries chunk citations.
- **After-sales:** check order ownership and Java eligibility rules, create a pending application with idempotency protection, then require staff approval before simulated refund execution. Approval uses status-conditional updates and records audit actions.

## Runtime and operations

The `dev` profile defaults to local H2 and in-memory AI/cache/vector adapters. The `prod` profile expects MySQL, Redis, and Qdrant URLs from environment variables. Actuator exposes health, metrics, and Prometheus scrape endpoints. Nginx disables buffering for SSE.

Database migrations are append-only under `src/main/resources/db/migration`. Add a new `V<number>__description.sql` migration for schema changes.
