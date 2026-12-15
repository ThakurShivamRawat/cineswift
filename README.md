# CineSwift

CineSwift is a movie ticket booking platform built with the MERN stack. It provides separate applications for customers, theatre hosts and administrators.

## Applications

| Application | Directory | Purpose |
|---|---|---|
| Customer | `cineswift customer/` | Browse movies, view shows and book seats |
| Theatre host | `cineswift hostfrontend/` | Manage theatres, screens, schedules and bookings |
| Admin | `cineswift admin/` | Manage platform data and operations |
| Backend API | `backend/` | Authentication, catalogue, inventory, bookings and tickets |

## Tech stack

- **Frontend:** React, Vite, JavaScript
- **Backend:** Node.js, Express.js
- **Database:** MongoDB with Mongoose
- **Supporting services:** Redis
- **Authentication and validation:** JWT, Zod
- **Security and operations:** Helmet, CORS, rate limiting, structured logging and metrics
- **Media and tickets:** Cloudinary integration, PDFKit and QRCode

## Core features

- Role-aware customer, host and admin access
- Movie catalogue and movie metadata management
- Theatre, auditorium, section and seat management
- Show scheduling, seat inventory and section-based pricing
- Temporary seat holds with expiry to reduce conflicting reservations
- Booking and cancellation workflows
- Mock payment flow for development and testing
- PDF ticket generation with QR codes
- Backend health and metrics endpoints

## Project structure

```text
CineSwift/
├── backend/                 # Express API, feature modules and tests
├── cineswift customer/      # Customer React application
├── cineswift hostfrontend/  # Theatre host React application
├── cineswift admin/         # Admin React application
├── Bruno/                   # Bruno API test collection
└── .gitignore
```

## Prerequisites

- Node.js and npm
- MongoDB
- Redis

## Setup

### 1. Backend

```bash
cd backend
npm install
```

Copy `.env.example` to `.env` and configure MongoDB, Redis, a strong JWT secret and the allowed frontend origins. Configure optional media/API credentials only when using those integrations.

Start the API:

```bash
npm run dev
```

The backend default port is `8081`.

### 2. Frontend applications

Run each application in a separate terminal:

```bash
cd "cineswift customer"
npm install
npm run dev
```

```bash
cd "cineswift hostfrontend"
npm install
npm run dev
```

```bash
cd "cineswift admin"
npm install
npm run dev
```

Configure each frontend's API base URL using its environment/configuration setup. Start MongoDB and Redis before using backend features that depend on them.

## Testing

Backend tests:

```bash
cd backend
npm test
npm run test:unit
npm run test:integration
```

The `Bruno/` directory contains API request collections for exercising endpoints and authorization scenarios. Frontend packages also include Playwright end-to-end test scripts.

## Important scope note

The payment gateway currently used by the project is a **mock implementation** for development and testing. It does not process real card, UPI or other live payments.

## Security

- Never commit `.env` files, credentials, JWT secrets or API keys.
- Use `.env.example` as the safe configuration template.
- Do not include real customer data or generated local test artifacts in commits.

---

Portfolio project by Shivam Rawat.
