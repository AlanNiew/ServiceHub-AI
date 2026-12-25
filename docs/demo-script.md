# Demo Script

Use a clean local development profile unless the demo specifically needs MySQL, Redis, or Qdrant. The local seed creates `demo_customer`, `demo_agent`, and `demo_admin`; all use the local-only password `Demo123456`. The customer has 20 orders in varied states, including logistics for shipped and completed orders. Do not enable demo data in production.

1. Open `/swagger-ui.html` and register or log in through `/api/auth`. Save the returned bearer token.
2. Create a chat session with `POST /api/chat/sessions`; ask a policy question with `POST /api/chat` and show the cited knowledge source. Repeat with `/api/chat/stream` to show SSE.
3. Use `GET /api/orders` to find an order belonging to the logged-in customer, then call `GET /api/orders/{id}/tracking` to show logistics.
4. Check `GET /api/aftersales/eligibility?orderNo=...&type=REFUND_ONLY`, then submit `POST /api/aftersales` with an `Idempotency-Key`. Repeat the same request and verify it returns the same application.
5. Log in as `demo_agent`, view `GET /api/approvals/pending`, and approve or reject the application. Log in as `demo_admin` to create a knowledge base or retry a failed refund. For refund failure/retry demonstrations, set `app.aftersales.simulate-failure-count` in the active profile before startup.
6. Verify customer access to another user's order/application is denied. Inspect approval history and operation audit records for the write operations.

Use only seeded or disposable demo accounts and orders. Do not paste production credentials or customer data into the demo.
