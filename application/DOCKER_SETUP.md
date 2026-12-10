# CineSwift — Local Backend Docker Setup Guide

This guide provides complete instructions for running the CineSwift backend locally using Docker and Docker Compose.

Frontend developers can clone or download the CineSwift repository, configure their local environment variables, and start the entire backend stack (Spring Boot 4, PostgreSQL 17, and Redis 7.4) using a single Docker Compose command — **without manually installing Java, Maven, PostgreSQL, or Redis**.

---

## 1. Prerequisites

Before starting, ensure the following software is installed on your Windows host:

1. **Docker Desktop for Windows** (v4.25 or higher recommended; includes Docker Engine 24+ and Docker Compose v2.20+):
   - Download from: [https://www.docker.com/products/docker-desktop/](https://www.docker.com/products/docker-desktop/)
   - Ensure the **WSL 2 backend** (Windows Subsystem for Linux) is selected during installation.
   - Start Docker Desktop from the Windows Start menu and ensure the whale icon in the taskbar shows **Docker Desktop is running**.
2. **Git for Windows** (or extract the project ZIP archive):
   - [https://git-scm.com/download/win](https://git-scm.com/download/win)
3. **Windows PowerShell** (pre-installed on Windows 10/11) or PowerShell 7 (`pwsh`).

> [!NOTE]
> You do **not** need to install Java, Maven, PostgreSQL, or Redis on your host machine. All runtime environments and dependencies are isolated inside Docker containers.

---

## 2. Directory Structure Overview

The Dockerized CineSwift backend project root contains:

```text
application/
├── Dockerfile                      # Multi-stage production build (Java 25 Eclipse Temurin)
├── docker-compose.yml              # Compose orchestration for postgres, redis, and backend
├── .dockerignore                   # Build context exclusions (keeps builds fast & secure)
├── .env.example                    # Environment variable template with descriptive placeholders
├── .gitignore                      # Git ignore rules (prevents .env and secrets leakage)
├── DOCKER_SETUP.md                 # This setup guide
├── FRONTEND_DEVELOPER_HANDOFF.md   # Complete API & workflow guide for frontend developers
├── pom.xml                         # Maven project descriptor (Spring Boot 4.1.1 / Java 25)
├── mvnw / mvnw.cmd                 # Maven wrapper scripts
└── src/                            # Application source code
```

---

## 3. Environment Configuration

### Step 3.1: Create your local `.env` file

Open Windows PowerShell, navigate to the `application` folder, and copy the `.env.example` template to `.env`:

```powershell
# Navigate to application root
cd D:\CineSwift\application

# Copy template to active environment file
Copy-Item .env.example .env
```

> [!CAUTION]
> **Security Rule:** Never commit your `.env` file to Git. The `.env` file is already listed in `.gitignore` and `.dockerignore`.

### Step 3.2: Configure Environment Variables

Open `.env` in your code editor (e.g., VS Code or Notepad). For local frontend development, the default template values are ready to use out-of-the-box, or you can customize them:

| Variable | Default Value | Description |
| :--- | :--- | :--- |
| `SPRING_PROFILES_ACTIVE` | `docker` | Activates Docker profile. Use `docker,dev` to seed demo customer accounts. |
| `DB_HOST` | `postgres` | Docker service hostname for PostgreSQL. |
| `DB_PORT` | `5432` | Internal PostgreSQL port. |
| `DB_NAME` | `cineswift_docker` | **Isolated Docker database name** (never connects to host databases). |
| `DB_USERNAME` | `cineswift` | PostgreSQL username. |
| `DB_PASSWORD` | *(User configured)* | Strong PostgreSQL password defined in your local `.env`. |
| `DB_HOST_PORT` | `5432` | Host port mapped to PostgreSQL (bound to `127.0.0.1`). Change to `5433` if host port 5432 is already in use. |
| `REDIS_HOST` | `redis` | Docker service hostname for Redis. |
| `REDIS_PORT` | `6379` | Internal Redis port. |
| `REDIS_PASSWORD` | *(empty by default)* | Optional Redis password. |
| `REDIS_DATABASE` | `0` | Redis database index. |
| `REDIS_HOST_PORT` | `6379` | Host port mapped to Redis (bound to `127.0.0.1`). Change to `6380` if host port 6379 is already in use. |
| `HOLD_TTL_SECONDS` | `600` | Seat hold duration (10 minutes). |
| `JWT_SECRET` | *(User configured)* | Unique HMAC-SHA256 signing key (minimum 64 hex characters / 256 bits) configured in `.env`. |
| `JWT_EXPIRATION_SECONDS` | `86400` | Token lifetime (24 hours). |
| `JWT_ISSUER` | `cineswift` | JWT issuer claim. |
| `CINESWIFT_ADMIN_EMAIL` | `admin@cineswift.com` | Email for bootstrap administrator account. |
| `CINESWIFT_ADMIN_PASSWORD`| *(User configured)* | Password for bootstrap administrator account (min 8 chars) configured in `.env`. |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000,http://localhost:5173` | Comma-separated URLs of your local frontend apps (e.g., Vite/React, Next.js). |
| `CINESWIFT_BUSINESS_TIMEZONE` | `Asia/Kolkata` | Standard operating timezone for all schedules and showtimes. |
| `CINESWIFT_POSTER_CLOUDINARY_ENABLED` | `false` | Cloudinary integration toggle (disabled by default for local testing). |

---

## 4. Starting the Backend Stack

### Start all containers in the background

In PowerShell, execute:

```powershell
docker compose up -d --build
```

### What happens during startup:
1. **PostgreSQL 17** (`cineswift-postgres`) starts and creates the isolated database `cineswift_docker`.
2. **PostgreSQL Health Check** runs `pg_isready` until the database is ready to accept connections.
3. **Redis 7.4** (`cineswift-redis`) starts and validates connectivity.
4. **Backend Builder Stage** pulls `eclipse-temurin:25-jdk`, downloads dependencies, compiles the Java 25 code, and packages `application.jar`.
5. **Backend Runtime Stage** pulls `eclipse-temurin:25-jre`, creates an unprivileged system user `cineswift`, and launches Spring Boot.
6. **Schema Initialization** runs automatically on startup: tables, constraints, foreign keys, and indexes are created without requiring manual SQL execution.
7. **Bootstrap Admin** is created automatically if not already present.

---

## 5. Checking Container Health & Status

To verify that all three containers are healthy and running:

```powershell
docker compose ps
```

**Expected output:**
```text
NAME                 IMAGE                COMMAND                  SERVICE    CREATED          STATUS                    PORTS
cineswift-backend    application-backend  "sh -c 'java $JAVA_O…"   backend    45 seconds ago   Up 40 seconds (healthy)   0.0.0.0:8080->8080/tcp
cineswift-postgres   postgres:17-alpine   "docker-entrypoint.s…"   postgres   50 seconds ago   Up 48 seconds (healthy)   0.0.0.0:5432->5432/tcp
cineswift-redis      redis:7.4-alpine     "sh -c ' if [ -n \"$…"   redis      50 seconds ago   Up 48 seconds (healthy)   0.0.0.0:6379->6379/tcp
```

### Verify Application Health via HTTP:

Test the public Actuator health endpoint from PowerShell or your browser:

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/actuator/health" | ConvertTo-Json
```

**Expected HTTP 200 response:**
```json
{
  "status": "UP"
}
```

---

## 6. Viewing Logs

You can view live, real-time color-coded logs from all services or filter by specific container:

```powershell
# View all logs in follow mode
docker compose logs -f

# View backend application logs only
docker compose logs -f backend

# View PostgreSQL database logs only
docker compose logs -f postgres

# View Redis logs only
docker compose logs -f redis

# View last 100 log lines from backend
docker compose logs --tail=100 backend
```

---

## 7. Stopping and Restarting

### Stop containers (preserves database & Redis data)

```powershell
docker compose stop
```

To resume stopped containers without rebuilding:
```powershell
docker compose start
```

### Stop and remove containers (preserves persistent volumes)

```powershell
docker compose down
```

### Restart only the backend service (e.g. after editing `.env`)

```powershell
docker compose restart backend
```

### Rebuild and restart after changing Java source code

If you modify source code or pull new Git commits:

```powershell
docker compose up -d --build backend
```

### Complete Reset (Wipes all database and Redis data)

> [!WARNING]
> Running `docker compose down -v` removes all Docker named volumes (`cineswift_postgres_data` and `cineswift_redis_data`). This permanently deletes all local test data, bookings, users, and schedules. Use this only when you want a completely fresh, empty database.

```powershell
docker compose down -v
```

---

## 8. Troubleshooting

### Issue 1: Port Conflict on Host (`5432` or `6379`)
- **Symptom:** `Error starting userland proxy: listen tcp4 0.0.0.0:5432: bind: address already in use`
- **Cause:** You already have PostgreSQL or Redis running locally on your Windows machine.
- **Resolution:** You do not need to uninstall your local PostgreSQL or Redis. Simply change the host port mapping in your `.env` file:
  ```env
  DB_HOST_PORT=5433
  REDIS_HOST_PORT=6380
  ```
  Then restart with `docker compose up -d`. The backend container connects internally via the Docker network, so its internal connections are unaffected.

### Issue 2: Docker Desktop Engine Not Running
- **Symptom:** `failed to connect to the docker API at npipe:////./pipe/dockerDesktopLinuxEngine`
- **Resolution:**
  1. Open the Windows Start menu.
  2. Search for and launch **Docker Desktop**.
  3. Wait until the status in the bottom-left corner of the Docker Desktop window turns green ("Engine running").
  4. Rerun your PowerShell command.

### Issue 3: Backend Container Fails Health Check or Exits
- **Check logs:**
  ```powershell
  docker compose logs --tail=200 backend
  ```
- **Common causes:**
  - `JWT_SECRET` is too short: Ensure your `JWT_SECRET` in `.env` is at least 64 hex characters (32 bytes).
  - Memory exhaustion: In Docker Desktop Settings -> Resources, allocate at least 4 GB of RAM to the Docker engine.

### Issue 4: CORS Errors in Frontend Browser Console
- **Symptom:** `Access to fetch at 'http://localhost:8080/api/...' from origin 'http://localhost:5173' has been blocked by CORS policy`
- **Resolution:** Verify that your frontend's exact origin (including protocol and port, without trailing slash) is included in `CORS_ALLOWED_ORIGINS` in `.env`:
  ```env
  CORS_ALLOWED_ORIGINS=http://localhost:3000,http://localhost:5173,http://127.0.0.1:5173
  ```
  After editing `.env`, restart the backend:
  ```powershell
  docker compose restart backend
  ```

---

## 9. Optional: Exporting & Importing Docker Image

If you need to share the pre-built Docker image with another developer who cannot build it locally:

```powershell
# Save built image to tar archive
docker save -o cineswift-backend.tar cineswift-backend:latest

# On developer's machine: load image from tar archive
docker load -i cineswift-backend.tar
```

> [!NOTE]
> Normally, sharing the source code with `docker-compose.yml` and `Dockerfile` is preferred because Docker Compose automatically builds the image on any platform.
