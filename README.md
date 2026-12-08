# Indian Meal Planner (MVP)

Budget-aware, diet-safe meal planning and grocery list engine for Indian households.

## Architecture Overview

- **Backend**: Java 21, Spring Boot 3.5 (modular monolith), Spring Security (stateless JWT), Spring Data JPA, Flyway, PostgreSQL 16
- **Optimizer** *(Phase 5)*: Google OR-Tools CP-SAT (`ortools-java:9.9.3963`)
- **Frontend** *(Phase 6)*: Vite, React 18, TypeScript (strict), Tailwind CSS v4, React Router, TanStack Query, `react-hook-form` + `zod`, `openapi-typescript` + `openapi-fetch`

See [docs/architecture.md](docs/architecture.md) for module boundaries and phase progression.

## Prerequisites

- JDK 21+ (`mvn` uses `--release 21`)
- Apache Maven 3.9+
- Node.js 20+ / 22+ & npm
- Docker & Docker Compose (for containerized full-stack run and Testcontainers integration tests)
- **OR-Tools Native Runtime**: `com.google.ortools:ortools-java:9.9.3963` bundles JNI binaries for Windows x64, Linux x64/aarch64 (`glibc`), and macOS.
  - Linux containers/CI MUST use a `glibc`-based JDK image (`eclipse-temurin:21-jre-noble`, NOT Alpine `musl`). On startup, `OrToolsStartupSelfTest` solves a tiny CP-SAT model to fail fast if native libraries cannot load.

## Quick Start (Windows PowerShell — Local Development)

1. Copy `.env.example` to `.env`:
   ```powershell
   Copy-Item .env.example .env
   ```

2. Start PostgreSQL (`docker`):
   ```powershell
   docker compose up -d postgres
   ```

3. Run the backend with the `local` profile:
   ```powershell
   cd backend
   mvn spring-boot:run "-Dspring-boot.run.profiles=local"
   ```

4. In a second PowerShell terminal, run the frontend (`VITE_API_BASE_URL=http://localhost:8080` in `frontend/.env` or env):
   ```powershell
   cd frontend
   Copy-Item .env.example .env
   npm install
   npm run dev
   ```
   Open `http://localhost:5173`. Backend CORS defaults to allowing `http://localhost:5173` (configured via `CORS_ALLOWED_ORIGINS`).

## Full-Stack Container Run (Docker Compose)

Starts PostgreSQL, Spring Boot backend, and nginx frontend (`http://localhost:3000`, proxying `/api/` same-origin to `backend:8080`):
```powershell
docker compose up --build -d
```

## Authentication & Security Note (v1 JWT Trade-off)

- **No refresh token in v1**: Access JWTs are stored in memory (`memoryToken`) and mirrored in `localStorage` (`imp_access_token`) so sessions survive page reloads, and sent as `Authorization: Bearer <token>`. Any non-auth `401` response clears the token and returns to `/login`.
- **XSS trade-off**: Because the token is readable by same-origin JavaScript in `localStorage`, any successful XSS attack could exfiltrate the JWT until it expires. v1 mitigates this via strict React JSX escaping (no `dangerouslySetInnerHTML`), security response headers (`X-Content-Type-Options: nosniff`, `X-Frame-Options: SAMEORIGIN`), and short expiry (`86400s` default); moving to `HttpOnly; Secure; SameSite=Lax` cookies with refresh rotation is planned post-MVP.

## Regenerating API Types

After editing backend DTOs or OpenAPI annotations:
```powershell
mvn -B -f backend/pom.xml test -Dtest=Phase6WebMvcAndOpenApiTest
cd frontend
npm run gen:api
```

## Running Tests

- **Backend unit & WebMvc tests** (no Docker required):
  ```powershell
  mvn -B -f backend/pom.xml test
  ```
- **Backend full verification (`*IT` PostgreSQL Testcontainers; requires Docker)**:
  ```powershell
  mvn -B -f backend/pom.xml verify
  ```
- **Frontend typecheck, lint, Vitest/MSW unit tests & production build**:
  ```powershell
  cd frontend
  npm run typecheck
  npm run lint
  npm test
  npm run build
  ```
- **Playwright E2E & Lighthouse Accessibility Check (`>= 90`)**:
  ```powershell
  cd frontend
  npx playwright test
  ```
  (Set `$env:E2E_LIVE_STACK="true"` when running against the live `docker compose` stack on `http://localhost:3000`, followed by `npm run audit:a11y`.)
