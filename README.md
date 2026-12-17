# ⚡ SurgeDynamic Enterprise — Distributed Dynamic Pricing & Market Intelligence Platform

An enterprise-grade **B2B Dynamic Pricing API-as-a-Service** built with **Java 21, Spring Boot, Redis, Caffeine, PostgreSQL/PostGIS, and React**. Engineered across **10 modular domains (120 capabilities)** featuring sub-millisecond pricing evaluation, atomic single-use quote price locks, multi-level caching with stampede protection, geospatial polygon resolution, predictive demand forecasting, and zero-trust API governance.

---


## 🚀 Live Demo & Deployment

[![Live Dashboard](https://img.shields.io/badge/Live-Dashboard-00C853?style=for-the-badge&logo=vercel&logoColor=white)](https://surgedynamic-enterprise.vercel.app)
[![Live API](https://img.shields.io/badge/Live-REST_API-46E3B7?style=for-the-badge&logo=render&logoColor=white)](https://surgedynamic-backend.onrender.com)
[![OpenAPI](https://img.shields.io/badge/OpenAPI-3.1-85EA2D?style=for-the-badge&logo=swagger&logoColor=white)](https://surgedynamic-backend.onrender.com/v3/api-docs)
[![GitHub](https://img.shields.io/badge/GitHub-Repository-181717?style=for-the-badge&logo=github&logoColor=white)](https://github.com/ghausiyaansari77-art/surgedynamic-enterprise)

| Resource | Access |
| :--- | :--- |
| 🌐 Live Dashboard | [Launch Application](https://surgedynamic-enterprise.vercel.app) |
| ⚡ Backend REST API | [Access API](https://surgedynamic-backend.onrender.com) |
| 📚 OpenAPI 3.1 Specification | [API Specification](https://surgedynamic-backend.onrender.com/v3/api-docs) |
| 📖 Swagger UI | [Interactive API Documentation](https://surgedynamic-backend.onrender.com/swagger-ui/index.html) |
| 💻 Source Code | [GitHub Repository](https://github.com/ghausiyaansari77-art/surgedynamic-enterprise) |

### ☁️ Deployment Infrastructure

- **Frontend:** Vercel
- **Backend:** Render
- **API Architecture:** REST & Server-Sent Events (SSE)
- **API Documentation:** OpenAPI 3.1

---

## 🏗️ System Architecture

    Incoming Request ──▶ [API Gateway Filter: REQ-ID | IP Allowlist | Replay Nonce Guard | Token Bucket RL]
                               │
                               ▼
                        [L1 Caffeine Cache (~0.01ms)] ──Miss──▶ [L2 Redis Cache] ──Miss──▶ [Singleflight Stampede Guard (1 DB Query)]
                               │
                               ▼
                        [Deterministic Surge Engine: Sigmoid / Exponential / Linear + GeoJSON Polygon Priority]
                               │
                               ├──▶ [Governance Guardrails: Kill Switch (1.0x) | Fairness Cap | Shadow Pricing V1 vs V2]
                               ├──▶ [Atomic Quote Lock (QTE-XXXX) & Idempotency Store]
                               └──▶ [Transactional Outbox] ──Async Fan-Out──▶ Audit | Analytics | HMAC Webhooks

---

## 📊 Verified Performance & Reliability Benchmarks

| Engineering Benchmark | Measured Result | Architecture Mechanism |
| :--- | :--- | :--- |
| **Cold vs. Warm API Latency Drop** | **71.5% reduction** (`401.6 ms` → `114.6 ms` E2E) | Two-tier L1 Caffeine + L2 Redis caching |
| **In-Process P50 Latency & Throughput** | **`1.91 ms` P50** • **`1,293.8 req/s`** | Stateless concurrent pricing pipeline |
| **Cache Stampede DB Query Reduction** | **99.5% reduction** (`200` concurrent misses → **`1` DB query**) | Singleflight `CompletableFuture` coalescing |
| **Concurrent Redemption Race Safety** | **`0` duplicate redemptions** (`50` simultaneous threads) | Atomic single-use quote lock state machine |
| **Redis Outage Availability** | **100% uptime (`200 OK`)** during fault injection | 3-state Circuit Breaker + L1 graceful degradation |

---

## 🧩 10 Core Platform Modules (120 Capabilities)

1. **Core Dynamic Pricing Engine:** Multi-curve surge calculation (`LINEAR`, `EXPONENTIAL`, `SIGMOID`), tiered distance slabs, storm safety policies, and deterministic breakdown.
2. **Quote Lifecycle & Idempotency:** Atomic price locks (`QTE-XXXX`), TTL expiry enforcement, idempotency keys, and race-safe single-use redemption.
3. **Multi-Tenant B2B SaaS & Governance:** Tenant isolation, RBAC (`OWNER`, `ADMIN`, `ANALYST`, `DEVELOPER`), SHA-256 API key hashing, immutable policy versions, and usage metering.
4. **Geospatial Intelligence & Heatmaps:** OpenStreetMap + GeoJSON polygon geofences, 5-tier choropleth heatmaps, real-time SSE streams, priority-resolved overlapping polygons (`P100 > P95 > P50`), and PostGIS `GiST` indexing.
5. **Predictive Market Intelligence:** 15m/30m/60m demand & supply forecasts, Z-score anomaly detection, weather/event surge estimation, `MAE`/`RMSE` tracking, and human-in-the-loop recommendations.
6. **Distributed Systems & Scale:** L1 Caffeine + L2 Redis cache, Singleflight stampede guard, Circuit Breaker, Transactional Outbox async fan-out, HikariCP telemetry, and `503` backpressure load shedding.
7. **Zero-Trust Security & API Gateway:** 4 rate-limiting algorithms (`Token Bucket`, `Sliding Window`, `Fixed Window`, `Leaky Bucket`), replay attack nonce protection, enterprise IP allowlisting, AES-256-GCM encryption, and dependency CVE scanning.
8. **Analytics & Observability:** Live pricing audit ledger, historical surge trend charts, Jaeger-style distributed trace waterfalls, searchable JSON logs, and real `SLI / SLO / SLA` error budget tracking.
9. **Pricing Governance & Reliability:** Emergency Kill Switch (`1.0x`), fairness caps, Shadow Pricing (`V1` vs. `V2`), A/B experiments, instant rule rollback, point-in-time DR backup/restore, and SHA-256 tamper-evident audit chain.
10. **Developer Platform & SDKs:** OpenAPI 3.1 specification, interactive Sandbox playground, `V1`/`V2` API versioning, reusable Java & JavaScript SDKs (`sdk-java/`, `sdk-js/`), and HMAC-signed webhooks with retry logs.

---

## 🖥️ Platform Dashboard & Screenshots

### 01 — Dynamic Pricing Engine
<img width="500"  alt="Screenshot 2026-12-17 185905" src="https://github.com/user-attachments/assets/f4b95a7f-1446-4267-89bc-0457c3724576" />

### 02 — Quote Lifecycle & Idempotency
<img width="500"  alt="Screenshot 2026-12-17 190534" src="https://github.com/user-attachments/assets/e9fae7ee-bc6e-4c1c-b316-0400bd4237c7" />


### 03 — Multi-Tenant B2B Governance
<img width="500"  alt="Screenshot 2026-12-17 190643" src="https://github.com/user-attachments/assets/f4c405dc-9278-43aa-93cd-8274ef6896c3" />


### 04 — Geospatial Intelligence & Live Heatmaps
<img width="500"  alt="Screenshot 2026-12-17 191000" src="https://github.com/user-attachments/assets/6f50c55f-e410-4936-b658-09c11cefb8bb" />


### 05 — Predictive Market Intelligence
<img width="500"  alt="Screenshot 2026-12-17 191116" src="https://github.com/user-attachments/assets/ce96a096-5d2e-402b-9411-b9c29a5dbd38" />


### 06 — Distributed Systems & Performance
<img width="500"  alt="Screenshot 2026-12-17 191226" src="https://github.com/user-attachments/assets/488f53ef-33b4-47b5-8f92-8fb5707b32f5" />


### 07 — Zero-Trust Security & API Gateway
<img width="500"  alt="Screenshot 2026-12-17 191343" src="https://github.com/user-attachments/assets/918aaf6f-1f95-4568-8b71-a15c9552296c" />


### 08 — Analytics & Observability
<img width="500"  alt="Screenshot 2026-12-17 191452" src="https://github.com/user-attachments/assets/7d9936af-9075-41b2-bbdf-f731cc6c5afb" />


### 09 — Pricing Governance & Reliability
<img width="500"  alt="Screenshot 2026-12-17 191731" src="https://github.com/user-attachments/assets/056f1b9a-7fb6-4f12-a2cf-1cf6b3adbd54" />


### 10 — Developer Platform & SDKs
<img width="500"  alt="Screenshot 2026-12-17 191838" src="https://github.com/user-attachments/assets/421c9f30-4b73-4c5f-b3aa-11ba7929c261" />


---

## 🚀 Quickstart

### 1. Clone & Configure Environment
    git clone https://github.com/ghausiyaansari77-art/surgedynamic-enterprise.git
    cd surgedynamic-enterprise
    cp .env.example .env
    cp surgedynamic-frontend/.env.example surgedynamic-frontend/.env

### 2. Run Backend (`Spring Boot` on Port `8087`)
    cd surgedynamic-backend
    ./mvnw spring-boot:run

### 3. Run Frontend (`React + Vite` on Port `5173`)
    cd surgedynamic-frontend
    npm install
    npm run dev

### 4. Integrate via Java SDK (`sdk-java/SurgeDynamicClient.java`)
    SurgeDynamicClient client = new SurgeDynamicClient("sd_live_enterprise_demo_2026");
    PriceQuote quote = client.calculateQuote("INDORE_CENTRAL", 140, 32, 8.5, 20);
    System.out.println("Quote ID: " + quote.getQuoteId() + " | Final Price: " + quote.getFinalPrice());

---

## 🛠️ Tech Stack
* **Backend:** Java 21, Spring Boot, Spring Data JPA, Spring Data Redis, Caffeine Cache, HikariCP
* **Frontend:** React, Vite, Tailwind CSS, Leaflet / OpenStreetMap, Server-Sent Events (SSE)
* **Database & Geo:** PostgreSQL / PostGIS (`ST_Covers` + `GiST`), H2 In-Memory (Zero-Config Local Mode)
* **Security & Resilience:** SHA-256 API Keys, HMAC-SHA256 Webhooks & Tokens, AES-256-GCM, 3-State Circuit Breaker

---

## 👩‍💻 Author

### Ghausiya Ansari

**Creator & Developer of SurgeDynamic Enterprise**

Passionate about Backend Engineering, Distributed Systems,
Scalable System Design, API Infrastructure, Performance
Optimization, and building reliable software solutions
for real-world engineering challenges.

[![GitHub](https://img.shields.io/badge/GitHub-ghausiyaansari77--art-181717?style=for-the-badge&logo=github)](https://github.com/ghausiyaansari77-art)

---

## ⭐ Support the Project

If you find this project interesting, consider giving
the repository a star.

**Designed & Developed by Ghausiya Ansari**

*Building scalable systems. Engineering for reliability.
Solving real-world problems.*
