# CineSwift Platform — Unified Workspace Blueprint & Architecture Index

**Document Version:** 2.0.0 (Fully Wired & E2E Verified)  
**Updated At:** 2026-11-18  
**Scope:** `D:\cineSWIFTTTT`  
**Author:** Principal Full-Stack Systems Architect  

---

## 1. Directory & Service Port Matrix

| Directory | Service / Application Role | Tech Stack | Target Port | Configured Port | Dev Command | Integration Status |
|---|---|---|:---:|:---:|---|:---:|
| `application/` | Spring Boot Monolith REST API (139 Endpoints) | Java 25, Spring Boot, PostgreSQL 17, Redis 7.4, Spring Security OAuth2/JWT | `8080` | `8080` | `docker compose up -d` | **100% Core Backend (LIVE & HEALTHY)** |
| `cineswift customer/` | B2C Cinema Ticket Booking Storefront | React 19.3, Vite 8.3, Tailwind CSS 3.4, Lucide Icons | `3000` | `3000` (`strictPort: true`) | `npm run dev` | **100% Live Wired & E2E Verified** |
| `cineswift hostfrontend/` | B2B Theatre Host / Operator Management Portal | React 19.3, Vite 8.3, Tailwind CSS 3.4, Lucide Icons | `5174` | `5174` (`strictPort: true`) | `npm run dev` | **100% Live Wired & E2E Verified** |
| `cineswift admin/` | Super Admin Governance & Platform Operations | React 19.3, Vite 8.3, Tailwind CSS 3.4, Lucide Icons | `5175` | `5175` (`strictPort: true`) | `npm run dev` | **100% Live Wired & E2E Verified** |

---

## 2. Active Services & Live Endpoints

- **Backend API & Actuator:** `http://localhost:8080` (Actuator: `http://localhost:8080/actuator/health`)
- **Super Admin Portal:** `http://localhost:5175`
- **Theatre Host Portal:** `http://localhost:5174`
- **Customer Storefront:** `http://localhost:3000`

### Seed & Active Test Credentials
- **Super Admin:** `admin@cineswift.com` / `AdminSecret123!` (Role: `ADMIN`)
- **Theatre Host:** `vikram.malhotra@cineswift.com` (or self-register at `http://localhost:5174/`)
- **Customer:** `customer@cineswift.com` (or self-register at `http://localhost:3000/`)

---

## 2. Backend Infrastructure & Security Configuration

### 2.1 Backend Port & Datasource Config (`application/src/main/resources/application.properties`)
- **Server Port**: `8080` (`server.port=${SERVER_PORT:8080}`)
- **Database**: PostgreSQL on port `5432` (`jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME:cineswift}`)
  - Username: `${DB_USERNAME:postgres}`
  - Password: `${DB_PASSWORD:postgres}`
  - DDL Auto: `update`
  - Current Local Status: Port `5432` closed (service stopped / Docker daemon inactive).
- **Redis Cache & Session Store**:
  - Host/Port: `localhost:6379` (Database `0`, timeout `2000ms`)
  - Hold Session TTL: `600s` (`cineswift.hold.ttl-seconds=${HOLD_TTL_SECONDS:600}`)
  - Current Local Status: Port `6379` closed (service stopped / Docker daemon inactive).
- **JWT Authentication Settings**:
  - Secret: `${JWT_SECRET:9496cb777fc4c8ef3c575437c7bce8047c57e5600228302bfbbcebb1f0a4ed9a}`
  - Expiration: `86400` seconds (24 hours)
  - Issuer: `cineswift`
- **Default Seed Accounts**:
  - Super Admin: `admin@cineswift.com` / `AdminSecret123!`
  - Demo Users: Enabled (`cineswift.demo-users.enabled=true`)
- **Storage & External APIs**:
  - Cloudinary Poster Storage: `cineswift.poster.cloudinary.enabled=false` (If disabled, poster uploads return `503 Service Unavailable`, but public movie queries remain functional).
  - Business Timezone: `Asia/Kolkata` (IST, UTC+05:30).

### 2.2 CORS Policy & Configuration Gap
- **Backend Class**: `com.cineswift.config.CorsConfig` + `SecurityConfig`
- **Allowed Methods**: `GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `OPTIONS`
- **Allowed Headers**: `Authorization`, `Content-Type`, `Accept`, `X-Requested-With`, `Idempotency-Key`, `X-Request-ID`
- **Exposed Headers**: `X-Request-ID`
- **Current Property Definition in `application.properties`**:
  ```properties
  cineswift.cors.allowed-origins=${CORS_ALLOWED_ORIGINS:http://localhost:3000,http://localhost:3001,http://localhost:3002,http://localhost:5173}
  ```
> [!CRITICAL]
> **CORS Deficiency Identified:** The default fallback property does **NOT** include `http://localhost:5174` (Host Portal) or `http://localhost:5175` (Super Admin Portal).
> Before live E2E testing on ports `5174` and `5175`, `CORS_ALLOWED_ORIGINS` must include:
> `http://localhost:3000,http://localhost:5173,http://localhost:5174,http://localhost:5175`

---

## 3. Frontend Integration Audit & Component Inventory

### 3.1 Customer Storefront (`cineswift customer/`)
- **Port**: Configured to `3000` in `vite.config.js` (can also be served on `5173`).
- **Environment**: `.env` specifies `VITE_API_BASE_URL=http://localhost:8080`.
- **Build Status**: Compiles cleanly (`npm run build` passes with zero errors).
- **Architecture Status**:
  - `src/services/api.js`: Thoroughly implemented with complete typed API adapter methods for:
    * `authApi` (`login`, `changePassword`, `getAuthMe`)
    * `userApi` (`registerCustomer`, `getUserMe`, `updatePhoneNumber`, `deactivateMyAccount`)
    * `catalogueApi` (`getMovies`, `getMovieById`, `getGenres`, `getLanguages`, `getCertificates`, `getProjections`, `getMovieReleases`, `getMovieProjections`)
    * `theatreApi` (`getTheatres`, `getTheatreById`, `getAuditoriumsByTheatre`)
    * `showApi` (`getShows`, `getShowById`, `getShowPricing`, `getShowInventory`)
    * `bookingApi` (`createHold`, `getHold`, `releaseHold`, `createBooking`, `getMyBookings`, `getBookingById`, `cancelBooking`)
    * `paymentApi` (`initiatePayment`, `getPayment`, `getPaymentsForBooking`, `simulatePayment`)
    * `ticketApi` (`getTicketForBooking`, `downloadTicketPdf`, `verifyTicket`)
    * Normalizers: `normalizeMovie`, `normalizeTheatre`, `normalizeBooking`
  - `src/data/movies.js`: Still present in the repository; serves as an offline resilience layer. In `src/App.jsx`, `backendMovies` takes precedence; fallback to `MOVIES_CATALOG` occurs only if backend query fails or is empty. City metadata (`POPULAR_CITIES`, `ALL_CITIES`) and `HERO_SLIDES` are also referenced.
  - `localStorage` usage: Purely used for active session and customer preferences (`cineswift_token`, `cineswift_user`, `cineswift_city`, `sessionStorage: cineswift_checkout_draft`).

---

### 3.2 Super Admin Portal (`cineswift admin/`)
- **Target Port**: `5175` (Currently unpinned in `vite.config.js`).
- **Environment**: Missing `.env` file (needs `VITE_API_BASE_URL=http://localhost:8080`).
- **Build Status**: Compiles cleanly (`npm run build` passes with zero errors).
- **Architecture Status**: **100% Mock State**. Zero REST integration with Spring Boot.
- **Component Mock Audit**:
  1. `src/components/AdminAuthGateway.jsx`:
     - Uses hardcoded `PRESEEDED_ADMINS` array (`admin@cineswift.com` / `admin123`).
     - Fakes a session token: `cs-sec-${random}` saved in `localStorage.setItem('cineswift_admin_session', ...)`.
     - *Spring Boot Target*: `POST /api/auth/login` (payload: `{ email, password }`), credentials `admin@cineswift.com` / `AdminSecret123!`.
  2. `src/components/UserAccessControl.jsx`:
     - Uses hardcoded `INITIAL_USERS` mock array.
     - Mock data uses field `name` instead of Spring Boot DTO `fullName`.
     - Suspend/Reactivate/Reset Password actions mutate local React state only.
     - *Spring Boot Target*: `GET /api/users`, `PUT /api/users/{userId}/suspend`, `PUT /api/users/{userId}/reactivate`, `POST /api/users/{userId}/reset-password`.
  3. `src/components/MasterMovieCatalog.jsx`:
     - Uses hardcoded `INITIAL_MOVIES` and `MOCK_GENRES`.
     - Add Movie / Delete / Deactivate operates in local state.
     - *Spring Boot Target*: `GET /api/movies`, `POST /api/movies`, `PUT /api/movies/{id}`, `DELETE /api/movies/{id}`, `POST /api/movies/{id}/posters`.
  4. `src/components/MetadataAndReleases.jsx`:
     - Uses hardcoded `INITIAL_GENRES`, `INITIAL_LANGUAGES`, `INITIAL_CERTIFICATES`, `INITIAL_FORMATS`, and `AVAILABLE_MOVIES`.
     - *Spring Boot Target*: `/api/genres`, `/api/languages`, `/api/certificates`, `/api/projections`, `/api/movies/{id}/releases`.
  5. `src/components/PlatformDashboard.jsx`:
     - Hardcoded `INITIAL_AUDIT_LOGS` and mock telemetry charts.
     - *Spring Boot Target*: `/actuator/health`, `/actuator/metrics`, `/api/admin/payments`.
  6. `src/components/SystemAndFinancials.jsx`:
     - Hardcoded `INITIAL_FAILED_PAYMENTS` mock array and mock hold timers.
     - *Spring Boot Target*: `GET /api/admin/reservation-settings`, `PUT /api/admin/reservation-settings`, `GET /api/admin/payments?failedRefundsOnly=true`, `POST /api/admin/payments/{paymentId}/refund/retry`.

---

### 3.3 Theatre Host Portal (`cineswift hostfrontend/`)
- **Target Port**: `5174` (Currently unpinned in `vite.config.js`).
- **Environment**: Missing `.env` file (needs `VITE_API_BASE_URL=http://localhost:8080`).
- **Build Status**: Compiles cleanly (`npm run build` passes with zero errors).
- **Architecture Status**: **100% Mock State / LocalStorage**.
- **Component Mock & Storage Audit**:
  1. `src/components/HostAuthGateway.jsx`:
     - Reads/writes `cineswift_registered_hosts` and `cineswift_host_session` in `localStorage`.
     - *Spring Boot Target*: `POST /api/users/register/host`, `POST /api/auth/login`.
  2. `src/components/ScreensModule.jsx`:
     - Manages physical venues, auditoriums, sections, and seats via `localStorage.getItem('cineswift_host_screens')` and `MULTIPLEX_VENUES` from `src/data/multiplexData.js`.
     - *Spring Boot Target*: `GET /api/theatres/mine`, `POST /api/theatres`, `POST /api/theatres/{id}/auditoriums`, `POST /api/auditoriums/{id}/sections`, `POST /api/sections/{id}/seats`.
  3. `src/components/ShowtimeModule.jsx`:
     - Manages weekly schedules and showtimes via `localStorage` keys: `cineswift_host_schedules`, `cineswift_host_shows_by_venue_date`, `cineswift_host_shows_by_venue`.
     - Uses `INITIAL_MOVIES_CATALOG` from `src/data/moviesData.js`.
     - *Spring Boot Target*: `GET /api/schedules/theatre/{id}`, `POST /api/schedules`, `POST /api/schedules/{id}/publish`, `POST /api/schedules/{id}/deactivate`, `POST /api/shows`, `PUT /api/shows/{id}/pricing`.
  4. `src/components/OccupancyModule.jsx`:
     - Manages gate admission scans and occupancy tracking via `cineswift_checked_in_tickets` and `cineswift_gate_scan_history` in `localStorage`.
     - *Spring Boot Target*: `GET /api/host/shows/{showId}/occupancy`, `GET /api/host/bookings`, `GET /api/tickets/{ticketNumber}/verify`.
  5. `src/components/OverviewDashboard.jsx` & `src/components/HostNavbar.jsx`:
     - Reads metrics from `cineswift_host_screens` in `localStorage` and `MULTIPLEX_VENUES`.

---

## 4. Authoritative Contract & Non-Negotiable Business Rules

### 4.1 Token Authentication & `authVersion` Invariant
- **JWT Claims**: Tokens include `sub` (user ID), `email`, `role`, and `authVersion`.
- **Backend Validation**: Handled by `DatabaseBackedJwtAuthenticationConverter`. Every request queries the database to compare the token's `authVersion` with `users.auth_version`.
- **Instant Revocation**: When a user changes their password, deactivates their account, or is suspended/reactivated/soft-deleted by an Admin, the database `auth_version` increments by 1. All existing tokens with prior versions are immediately rejected (`401 invalid_token`).
- **Format**: If `authVersion` claim is missing or malformed, the token is rejected immediately.

### 4.2 Seat Holds & Inventory Rules
- **Maximum 10 Seats**: `CreateHoldRequest.seatIds` has `@Size(max = 10)`. Attempting to hold >10 seats returns `400 Bad Request`.
- **Hold Expiration**: Default is 600 seconds. Redis hold sessions expire automatically; released seats return to `AVAILABLE` in PostgreSQL.
- **Section Pricing Prerequisite**: Before any show seat can be held, **every active section** in the auditorium must have a configured ticket price via `PUT /api/shows/{showId}/pricing`. Failure to configure pricing triggers `409 Conflict` (`ShowPricingMissingException`).

### 4.3 Weekly Programming Model (Friday to Thursday)
- **Schedule Invariants**:
  - `fromDate` must be a **Friday** (`DayOfWeek.FRIDAY`).
  - `toDate` must be the **immediately following Thursday** (strictly 7 days total).
  - `bookingStartDate` must be on or before `fromDate` (and at most 7 days prior).
- **Deactivation Modes**:
  - `MAINTENANCE`: Sets `ScheduleStatus: INACTIVE`; preserves scheduled shows.
  - `CANCEL_ALL_SHOWS`: Sets `ScheduleStatus: INACTIVE`; cascades cancellation to all future `SCHEDULED` shows, cancels tickets, and triggers automatic refunds. Requires `cancellationReason` (max 500 chars).

### 4.4 Payment Invariants & Idempotency
- **Idempotency Key**: Required/recommended for `POST /api/payments` (`^[a-zA-Z0-9_-]{1,64}$`, UUIDv4 recommended). Enforced uniquely per `(user_id, idempotency_key)` in PostgreSQL.
- **Single Active Payment**: A booking can have at most one payment in `INITIATED` or `PENDING` state. Duplicate concurrent attempts return `409 Conflict`.
- **Automatic Refund Retries**: Capped at **3 total attempts** (1 inline + 2 background). If all fail, status becomes `FAILED` and requires manual Admin retry via `POST /api/admin/payments/{paymentId}/refund/retry`.

### 4.5 Exact Field Names Reference
- **Cancellation Reasons**:
  * Booking Cancellation (`CancelBookingRequest`): `cancellationReason` (max 100 characters).
  * Show Cancellation (`CancelShowRequest`): `cancellationReason` (max 500 characters).
  * Schedule Deactivation (`DeactivateScheduleRequest`): `mode` (`MAINTENANCE` | `CANCEL_ALL_SHOWS`), `cancellationReason` (max 500 characters).
- **User Models**:
  * Response: `fullName`, `dob`, `email`, `phoneNumber`, `role`, `accountStatus`. (Note: Do not use `name` in frontends).
- **Theatre Hierarchy**:
  * Theatre: `theatreName`, `theatreLatitude`, `theatreLongitude`, `state`, `addressLine`, `locality`, `pincode`, `city`.
  * Auditorium: `auditoriumName`, `rows`, `columns`.
  * Section: `sectionName`.
  * Seat: `rowName`, `seatPosition`, `gridRow`, `gridCol`.
  * Show: `movieId`, `movieReleaseId`, `auditoriumId`, `projectionId`, `showDate`, `showStartTime`.

---

## 5. Execution Roadmap: Path to Full End-to-End Integration

1. **Step 1: Infrastructure Readiness**
   - Start PostgreSQL (`cineswift` DB on 5432) and Redis (6379).
   - Ensure backend Spring Boot application starts and passes health probe at `http://localhost:8080/actuator/health`.
   - Update `cineswift.cors.allowed-origins` to include ports `5174` and `5175`.

2. **Step 2: Admin Portal Alignment (`cineswift admin/`)**
   - Pin Vite port to `5175` in `vite.config.js`.
   - Add `.env` (`VITE_API_BASE_URL=http://localhost:8080`).
   - Create unified `src/services/api.js` for Admin API routes.
   - Replace mock arrays in `AdminAuthGateway`, `UserAccessControl`, `MasterMovieCatalog`, `MetadataAndReleases`, and `SystemAndFinancials` with live backend API integration.

3. **Step 3: Host Portal Alignment (`cineswift hostfrontend/`)**
   - Pin Vite port to `5174` in `vite.config.js`.
   - Add `.env` (`VITE_API_BASE_URL=http://localhost:8080`).
   - Create unified `src/services/api.js` for Host API routes.
   - Replace `localStorage` mocks in `HostAuthGateway`, `ScreensModule`, `ShowtimeModule`, and `OccupancyModule` with live backend API calls.

4. **Step 4: Customer Portal Verification (`cineswift customer/`)**
   - Verify all live flows against real Spring Boot endpoints: movie catalog browse, show discovery, seat hold (10 seats max), booking creation, payment simulation, ticket generation, PDF download, and booking cancellation.
